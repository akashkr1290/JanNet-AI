package com.jannetai.backend.society.household;

import com.jannetai.backend.society.SocietyContext;
import com.jannetai.backend.society.SocietyContext.CurrentSociety;
import com.jannetai.backend.society.SocietyJdbc;
import com.jannetai.backend.society.entity.HouseSide;
import com.jannetai.backend.society.entity.SocietyMembership;
import com.jannetai.backend.society.gate.GateAccess;
import com.jannetai.backend.society.gate.GateRules;
import com.jannetai.backend.society.gate.GateStore;
import com.jannetai.backend.society.gate.GateStore.EntryRow;
import com.jannetai.backend.society.household.dto.HouseholdDtos.ActivityResponse;
import com.jannetai.backend.society.household.dto.HouseholdDtos.HelperActivity;
import com.jannetai.backend.society.household.dto.HouseholdDtos.VehicleActivity;
import com.jannetai.backend.society.household.dto.HouseholdDtos.VisitorActivity;
import com.jannetai.backend.society.workforce.WorkforceStore;
import com.jannetai.backend.society.workforce.WorkforceStore.HelperRow;
import com.jannetai.backend.society.workforce.WorkforceStore.VisitRow;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

/**
 * The owner or co-owner of a rented flat looks at who came and left, the daily
 * help and the vehicles. They cannot change any of it; the tenant is told in
 * the app that the owner can see this.
 */
@Service
public class HouseholdActivityService {

    static final int MAX_DAYS = 30;

    private final SocietyJdbc societyJdbc;
    private final GateAccess access;
    private final GateStore gateStore;
    private final WorkforceStore workforceStore;

    public HouseholdActivityService(SocietyJdbc societyJdbc, GateAccess access, GateStore gateStore,
                                    WorkforceStore workforceStore) {
        this.societyJdbc = societyJdbc;
        this.access = access;
        this.gateStore = gateStore;
        this.workforceStore = workforceStore;
    }

    public ActivityResponse of(String unitId, Integer days) {
        CurrentSociety society = SocietyContext.require();
        SocietyMembership me = access.myFlats(society).stream()
                .filter(m -> m.getUnitPublicId().equals(unitId) && m.getRole().isOwnerLike()).findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN,
                        "Only the owner of the flat can see its activity"));
        if (HouseholdRules.managing(access.allResidentsOf(society, unitId)) != HouseSide.TENANT) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "The flat is not rented out. See Visitors");
        }
        int span = days == null ? 7 : days;
        if (span < 1 || span > MAX_DAYS) {
            throw new IllegalArgumentException("days must be 1 to " + MAX_DAYS);
        }
        LocalDateTime now = LocalDateTime.now();
        NamedParameterJdbcTemplate db = societyJdbc.current();
        Set<String> unit = Set.of(unitId);
        List<HelperRow> helpers = workforceStore.helpersForUnits(db, unit);
        List<VisitRow> visits = workforceStore.visitsBetween(db, helpers.stream().map(HelperRow::id).toList(),
                now.minusDays(span), now.plusMinutes(1));
        return new ActivityResponse(unitId, me.getUnitLabel(),
                gateStore.entriesForUnits(db, unit, null, now.minusDays(span), 500).stream()
                        .map(HouseholdActivityService::visitor).toList(),
                helpers.stream().map(h -> helper(h, visits, workforceStore.openVisit(db, h.id()).isPresent())).toList(),
                gateStore.vehiclesForUnits(db, unit).stream().map(v -> new VehicleActivity(
                        GateRules.displayPlate(v.plate()), v.vehicleType(), v.note(), v.createdAt())).toList());
    }

    private static VisitorActivity visitor(EntryRow e) {
        return new VisitorActivity(e.publicId(), e.kind(), e.visitorName(), e.guestCount(), e.company(),
                e.vehiclePlate() == null ? null : GateRules.displayPlate(e.vehiclePlate()), e.status().name(),
                e.decidedByName(), e.createdAt(), e.enteredAt(), e.exitedAt());
    }

    private static HelperActivity helper(HelperRow h, List<VisitRow> visits, boolean inside) {
        List<VisitRow> mine = visits.stream().filter(v -> v.helperId() == h.id()).toList();
        return new HelperActivity(h.name(), h.kind(), inside,
                mine.stream().map(VisitRow::inAt).max(LocalDateTime::compareTo).orElse(null),
                mine.stream().map(VisitRow::outAt).filter(t -> t != null).max(LocalDateTime::compareTo).orElse(null));
    }
}
