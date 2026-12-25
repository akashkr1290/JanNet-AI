package com.jannetai.backend.society.workforce;

import com.jannetai.backend.society.SocietyContext;
import com.jannetai.backend.society.SocietyContext.CurrentSociety;
import com.jannetai.backend.society.SocietyJdbc;
import com.jannetai.backend.society.audit.SocietyAudit;
import com.jannetai.backend.society.entity.MembershipStatus;
import com.jannetai.backend.society.entity.Society;
import com.jannetai.backend.society.entity.SocietyMembership;
import com.jannetai.backend.society.entity.SocietyRole;
import com.jannetai.backend.society.gate.GateAccess;
import com.jannetai.backend.society.gate.GateRules;
import com.jannetai.backend.society.helpdesk.HelpdeskStore;
import com.jannetai.backend.society.repository.SocietyMembershipRepository;
import com.jannetai.backend.society.repository.SocietyRepository;
import com.jannetai.backend.society.workforce.WorkforceRules.Geofence;
import com.jannetai.backend.society.workforce.WorkforceStore.DutyRow;
import com.jannetai.backend.society.workforce.WorkforceStore.LocationRow;
import com.jannetai.backend.society.workforce.dto.WorkforceDtos.DutyStatusResponse;
import com.jannetai.backend.society.workforce.dto.WorkforceDtos.GeofenceResponse;
import com.jannetai.backend.society.workforce.dto.WorkforceDtos.LocationAck;
import com.jannetai.backend.society.workforce.dto.WorkforceDtos.StaffAtGateResponse;
import com.jannetai.backend.society.workforce.dto.WorkforceDtos.WorkerLiveResponse;
import com.jannetai.backend.society.workforce.dto.WorkforceDtos.WorkersLiveResponse;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Worker duty (attendance) and the live map.
 *
 * <p>A worker, maintenance member or guard starts duty on their phone when they
 * reach the society (inside the boundary), or the guard marks them in at the
 * gate. While on duty the worker's phone sends its location; a point is kept
 * only when it is inside the boundary, at most once a minute, and every point is
 * deleted 24 hours later or when the duty ends. The maintenance team and the
 * Society Admin see workers on duty on a map.
 */
@Service
public class DutyService {

    private final SocietyJdbc societyJdbc;
    private final WorkforceStore store;
    private final HelpdeskStore helpdeskStore;
    private final SocietyMembershipRepository membershipRepository;
    private final SocietyRepository societyRepository;
    private final GateAccess access;
    private final SocietyAudit audit;

    public DutyService(SocietyJdbc societyJdbc, WorkforceStore store, HelpdeskStore helpdeskStore,
                       SocietyMembershipRepository membershipRepository, SocietyRepository societyRepository,
                       GateAccess access, SocietyAudit audit) {
        this.societyJdbc = societyJdbc;
        this.store = store;
        this.helpdeskStore = helpdeskStore;
        this.membershipRepository = membershipRepository;
        this.societyRepository = societyRepository;
        this.access = access;
        this.audit = audit;
    }

    // ----- my duty (worker, maintenance, guard) -----

    public DutyStatusResponse me() {
        CurrentSociety society = SocietyContext.require();
        SocietyMembership me = myDutyMembership(society);
        return status(society, societyJdbc.current(), me);
    }

    public DutyStatusResponse start(Double latitude, Double longitude, Double accuracy) {
        CurrentSociety society = SocietyContext.require();
        SocietyMembership me = myDutyMembership(society);
        NamedParameterJdbcTemplate db = societyJdbc.current();
        if (store.openDuty(db, society.userId()).isPresent()) {
            return status(society, db, me);
        }
        Optional<Geofence> fence = geofence(society, db);
        boolean hasPoint = latitude != null && longitude != null;
        if (fence.isPresent()) {
            if (!hasPoint) {
                throw new IllegalArgumentException("Turn on location to start duty");
            }
            if (!fence.get().contains(WorkforceRules.latitude(latitude), WorkforceRules.longitude(longitude))) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "You are outside the society. Start duty when you reach.");
            }
        }
        LocalDateTime now = LocalDateTime.now();
        String name = access.personName(society.userId());
        store.insertDuty(db, new DutyRow(0, UUID.randomUUID().toString(), society.userId(), me.getPublicId(), name,
                me.getRole().name(), now, "SELF", name, null, null, null));
        if (hasPoint && fence.isPresent()) {
            store.openDuty(db, society.userId()).ifPresent(d -> store.insertLocation(db, new LocationRow(d.id(),
                    society.userId(), latitude, longitude, WorkforceRules.accuracy(accuracy), now)));
        }
        return status(society, db, me);
    }

    public DutyStatusResponse end() {
        CurrentSociety society = SocietyContext.require();
        SocietyMembership me = myDutyMembership(society);
        NamedParameterJdbcTemplate db = societyJdbc.current();
        store.openDuty(db, society.userId()).ifPresent(d -> {
            store.endDuty(db, d.id(), LocalDateTime.now(), "SELF", access.personName(society.userId()));
            store.deleteLocationsOfDuty(db, d.id());
        });
        return status(society, db, me);
    }

    /** The worker's phone reports where it is. Kept only on duty, inside the boundary, once a minute. */
    public LocationAck reportLocation(Double latitude, Double longitude, Double accuracy) {
        CurrentSociety society = SocietyContext.require();
        myDutyMembership(society);
        double lat = WorkforceRules.latitude(latitude);
        double lng = WorkforceRules.longitude(longitude);
        NamedParameterJdbcTemplate db = societyJdbc.current();
        Optional<DutyRow> duty = store.openDuty(db, society.userId());
        if (duty.isEmpty()) {
            return new LocationAck(false, false, "Not on duty: location is not shared");
        }
        Optional<Geofence> fence = geofence(society, db);
        if (fence.isEmpty()) {
            return new LocationAck(false, false, "The Society Admin has not set the society boundary yet");
        }
        if (!fence.get().contains(lat, lng)) {
            return new LocationAck(false, false, "Outside the society: location is not shared");
        }
        LocalDateTime now = LocalDateTime.now();
        Optional<LocationRow> last = store.lastLocation(db, society.userId());
        if (last.isPresent() && last.get().dutyId() == duty.get().id()
                && Duration.between(last.get().recordedAt(), now).getSeconds() < WorkforceRules.MIN_LOCATION_SECONDS) {
            return new LocationAck(false, true, "Too soon: one point a minute is kept");
        }
        store.insertLocation(db, new LocationRow(duty.get().id(), society.userId(), lat, lng,
                WorkforceRules.accuracy(accuracy), now));
        return new LocationAck(true, true, "Shared with the maintenance team");
    }

    // ----- guard at the gate -----

    /** Guard desk: workers and the maintenance team with whether they are on duty. */
    public List<StaffAtGateResponse> staffAtGate() {
        CurrentSociety society = access.requireDesk();
        NamedParameterJdbcTemplate db = societyJdbc.current();
        Map<String, List<String>> trades = helpdeskStore.trades(db);
        Map<String, List<String>> tradeNames = helpdeskStore.tradeNames(db);
        Map<Long, DutyRow> open = openDutiesByUser(db);
        return fieldStaff(society).stream()
                .map(m -> {
                    DutyRow d = open.get(m.getUser().getUserId());
                    return new StaffAtGateResponse(m.getPublicId(), name(m), m.getRole().name(),
                            trades.getOrDefault(m.getPublicId(), List.of()),
                            tradeNames.getOrDefault(m.getPublicId(), List.of()), d != null,
                            d == null ? null : d.startedAt(), d == null ? null : d.startedVia());
                })
                .sorted(Comparator.comparing(StaffAtGateResponse::onDuty).reversed()
                        .thenComparing(StaffAtGateResponse::name, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    public StaffAtGateResponse guardMarkIn(String membershipId) {
        CurrentSociety society = access.requireDesk();
        SocietyMembership staff = staffMember(society, membershipId);
        NamedParameterJdbcTemplate db = societyJdbc.current();
        long userId = staff.getUser().getUserId();
        if (store.openDuty(db, userId).isEmpty()) {
            String guard = access.personName(society.userId());
            store.insertDuty(db, new DutyRow(0, UUID.randomUUID().toString(), userId, staff.getPublicId(), name(staff),
                    staff.getRole().name(), LocalDateTime.now(), "GUARD", guard, null, null, null));
            audit.record("STAFF_IN", "STAFF", staff.getPublicId(), name(staff) + " marked in at the gate");
        }
        return staffRow(db, staff);
    }

    public StaffAtGateResponse guardMarkOut(String membershipId) {
        CurrentSociety society = access.requireDesk();
        SocietyMembership staff = staffMember(society, membershipId);
        NamedParameterJdbcTemplate db = societyJdbc.current();
        store.openDuty(db, staff.getUser().getUserId()).ifPresent(d -> {
            if (store.endDuty(db, d.id(), LocalDateTime.now(), "GUARD", access.personName(society.userId()))) {
                store.deleteLocationsOfDuty(db, d.id());
                audit.record("STAFF_OUT", "STAFF", staff.getPublicId(), name(staff) + " marked out at the gate");
            }
        });
        return staffRow(db, staff);
    }

    // ----- live map (maintenance team, Society Admin) -----

    public WorkersLiveResponse workersLive() {
        CurrentSociety society = SocietyContext.require();
        if (!society.hasAnyRole(WorkforceRules.MAP_VIEWERS.toArray(SocietyRole[]::new))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only the maintenance team or the Society Admin can see this");
        }
        NamedParameterJdbcTemplate db = societyJdbc.current();
        Map<String, List<String>> trades = helpdeskStore.trades(db);
        Map<String, List<String>> tradeNames = helpdeskStore.tradeNames(db);
        Map<String, Integer> jobs = helpdeskStore.openJobCounts(db);
        Map<Long, DutyRow> open = openDutiesByUser(db);
        Map<Long, LocationRow> points = store.latestOnDuty(db);
        LocalDateTime liveAfter = LocalDateTime.now().minusMinutes(WorkforceRules.LIVE_MINUTES);
        List<WorkerLiveResponse> workers = fieldStaff(society).stream()
                .map(m -> {
                    long userId = m.getUser().getUserId();
                    DutyRow d = open.get(userId);
                    LocationRow p = d == null ? null : points.get(userId);
                    boolean live = p != null && p.recordedAt().isAfter(liveAfter);
                    return new WorkerLiveResponse(m.getPublicId(), name(m), m.getRole().name(),
                            trades.getOrDefault(m.getPublicId(), List.of()),
                            tradeNames.getOrDefault(m.getPublicId(), List.of()), jobs.getOrDefault(m.getPublicId(), 0),
                            d != null, d == null ? null : d.startedAt(),
                            live ? p.latitude() : null, live ? p.longitude() : null, live ? p.accuracyM() : null,
                            p == null ? null : p.recordedAt(), live);
                })
                .sorted(Comparator.comparing(WorkerLiveResponse::onDuty).reversed()
                        .thenComparing(WorkerLiveResponse::name, String.CASE_INSENSITIVE_ORDER))
                .toList();
        int onDuty = (int) workers.stream().filter(WorkerLiveResponse::onDuty).count();
        return new WorkersLiveResponse(geofenceResponse(society, db), onDuty, workers);
    }

    // ----- society boundary -----

    public GeofenceResponse geofence() {
        CurrentSociety society = SocietyContext.require();
        return geofenceResponse(society, societyJdbc.current());
    }

    public GeofenceResponse setGeofence(Double latitude, Double longitude, Integer radiusM) {
        CurrentSociety society = access.requireAdmin();
        double lat = WorkforceRules.latitude(latitude);
        double lng = WorkforceRules.longitude(longitude);
        int radius = WorkforceRules.radius(radiusM);
        NamedParameterJdbcTemplate db = societyJdbc.current();
        store.putSetting(db, WorkforceRules.KEY_LAT, String.valueOf(lat), society.userId());
        store.putSetting(db, WorkforceRules.KEY_LNG, String.valueOf(lng), society.userId());
        store.putSetting(db, WorkforceRules.KEY_RADIUS, String.valueOf(radius), society.userId());
        audit.record("GEOFENCE_CHANGED", "SOCIETY", society.publicId(),
                String.format(java.util.Locale.ROOT, "Centre %.5f, %.5f, radius %d m", lat, lng, radius));
        return geofenceResponse(society, db);
    }

    /** The boundary from the Society Admin's setting, else the society's own location with the default radius. */
    Optional<Geofence> geofence(CurrentSociety society, NamedParameterJdbcTemplate db) {
        GeofenceResponse r = geofenceResponse(society, db);
        return r.configured() ? Optional.of(new Geofence(r.latitude(), r.longitude(), r.radiusM())) : Optional.empty();
    }

    GeofenceResponse geofenceResponse(CurrentSociety society, NamedParameterJdbcTemplate db) {
        Optional<String> lat = store.setting(db, WorkforceRules.KEY_LAT);
        Optional<String> lng = store.setting(db, WorkforceRules.KEY_LNG);
        if (lat.isPresent() && lng.isPresent()) {
            int radius = store.setting(db, WorkforceRules.KEY_RADIUS).map(Integer::parseInt)
                    .orElse(WorkforceRules.DEFAULT_RADIUS_M);
            return new GeofenceResponse(true, Double.parseDouble(lat.get()), Double.parseDouble(lng.get()), radius, true);
        }
        Optional<Society> s = societyRepository.findById(society.societyId());
        Double sLat = s.map(Society::getLatitude).map(WorkforceRules::toDouble).orElse(null);
        Double sLng = s.map(Society::getLongitude).map(WorkforceRules::toDouble).orElse(null);
        if (sLat != null && sLng != null) {
            return new GeofenceResponse(true, sLat, sLng, WorkforceRules.DEFAULT_RADIUS_M, false);
        }
        return new GeofenceResponse(false, null, null, WorkforceRules.DEFAULT_RADIUS_M, false);
    }

    // ----- helpers -----

    private DutyStatusResponse status(CurrentSociety society, NamedParameterJdbcTemplate db, SocietyMembership me) {
        LocalDateTime now = LocalDateTime.now();
        LocalDate today = GateRules.indianDate(now);
        LocalDateTime[] day = GateRules.dayInUtc(today);
        LocalDateTime monthStart = GateRules.dayInUtc(today.withDayOfMonth(1))[0];
        List<DutyRow> duties = store.dutiesBetween(db, society.userId(), monthStart, day[1]);
        long minutes = 0;
        Set<LocalDate> days = new HashSet<>();
        for (DutyRow d : duties) {
            LocalDateTime end = d.endedAt() == null ? now : d.endedAt();
            LocalDateTime from = d.startedAt().isAfter(day[0]) ? d.startedAt() : day[0];
            LocalDateTime to = end.isBefore(day[1]) ? end : day[1];
            if (to.isAfter(from)) {
                minutes += Duration.between(from, to).toMinutes();
            }
            if (!d.startedAt().isBefore(monthStart)) {
                days.add(GateRules.indianDate(d.startedAt()));
            }
        }
        Optional<DutyRow> open = duties.stream().filter(d -> d.endedAt() == null).findFirst();
        GeofenceResponse fence = geofenceResponse(society, db);
        int jobs = helpdeskStore.openJobCounts(db).getOrDefault(me.getPublicId(), 0);
        return new DutyStatusResponse(open.isPresent(), open.map(DutyRow::publicId).orElse(null),
                open.map(DutyRow::startedAt).orElse(null), open.map(DutyRow::startedVia).orElse(null),
                open.map(DutyRow::startedByName).orElse(null), (int) minutes, days.size(), jobs,
                open.isPresent() && fence.configured() && WorkforceRules.FIELD_ROLES.contains(me.getRole()), fence);
    }

    private SocietyMembership myDutyMembership(CurrentSociety society) {
        return membershipRepository.findForUserInSociety(society.userId(), society.societyId(), MembershipStatus.APPROVED)
                .stream()
                .filter(m -> WorkforceRules.DUTY_ROLES.contains(m.getRole()))
                .min(Comparator.comparingInt((SocietyMembership m) -> m.getRole().ordinal()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN,
                        "Only workers, the maintenance team and guards go on duty"));
    }

    private List<SocietyMembership> fieldStaff(CurrentSociety society) {
        return membershipRepository.findInSociety(society.societyId(), MembershipStatus.APPROVED).stream()
                .filter(m -> WorkforceRules.FIELD_ROLES.contains(m.getRole()) && m.getUser() != null)
                .toList();
    }

    private SocietyMembership staffMember(CurrentSociety society, String membershipId) {
        return fieldStaff(society).stream()
                .filter(m -> m.getPublicId().equals(membershipId))
                .findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Staff member not found"));
    }

    private StaffAtGateResponse staffRow(NamedParameterJdbcTemplate db, SocietyMembership m) {
        Optional<DutyRow> d = store.openDuty(db, m.getUser().getUserId());
        return new StaffAtGateResponse(m.getPublicId(), name(m), m.getRole().name(),
                helpdeskStore.trades(db).getOrDefault(m.getPublicId(), List.of()),
                helpdeskStore.tradeNames(db).getOrDefault(m.getPublicId(), List.of()), d.isPresent(),
                d.map(DutyRow::startedAt).orElse(null), d.map(DutyRow::startedVia).orElse(null));
    }

    private Map<Long, DutyRow> openDutiesByUser(NamedParameterJdbcTemplate db) {
        Map<Long, DutyRow> open = new java.util.HashMap<>();
        store.openDuties(db).forEach(d -> open.putIfAbsent(d.userId(), d));
        return open;
    }

    private static String name(SocietyMembership m) {
        String n = m.getUser() == null ? null : m.getUser().getFullName();
        return n == null || n.isBlank() ? "Member" : GateRules.truncate(n, 120);
    }
}
