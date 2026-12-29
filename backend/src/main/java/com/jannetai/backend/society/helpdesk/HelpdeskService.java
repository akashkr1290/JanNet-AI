package com.jannetai.backend.society.helpdesk;

import com.jannetai.backend.entity.User;
import com.jannetai.backend.repository.UserRepository;
import com.jannetai.backend.society.SocietyContext;
import com.jannetai.backend.society.SocietyContext.CurrentSociety;
import com.jannetai.backend.society.SocietyJdbc;
import com.jannetai.backend.society.SocietyNotifier;
import com.jannetai.backend.society.entity.MembershipStatus;
import com.jannetai.backend.society.entity.SocietyMembership;
import com.jannetai.backend.society.entity.SocietyRole;
import com.jannetai.backend.society.helpdesk.HelpdeskStore.ComplaintRow;
import com.jannetai.backend.society.helpdesk.HelpdeskStore.NewComplaint;
import com.jannetai.backend.society.helpdesk.dto.ComplaintDetail;
import com.jannetai.backend.society.helpdesk.dto.ComplaintSummary;
import com.jannetai.backend.society.helpdesk.dto.HelpdeskCategoryResponse;
import com.jannetai.backend.society.helpdesk.dto.MediaItem;
import com.jannetai.backend.society.helpdesk.dto.WorkerOption;
import com.jannetai.backend.society.repository.SocietyMembershipRepository;
import com.jannetai.backend.storage.StoredObject;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * JanNet Society helpdesk inside the current society.
 *
 * <ul>
 *   <li>A resident (owner, tenant, family) files a complaint for one of their
 *       own approved flats, in any language, with up to 3 photos. ai-service
 *       picks the category; when it is not sure the complaint waits as
 *       NEEDS_CATEGORY for the maintenance team.</li>
 *   <li>The maintenance team (and Society Admin) sees every complaint, picks
 *       the category when AI was not sure and gives the job to a worker; the
 *       worker of the right trade with the fewest open jobs is suggested.</li>
 *   <li>A worker sees only the jobs given to them, starts one and marks it
 *       fixed with at least one after photo.</li>
 *   <li>Only the person who filed a complaint can cancel, close or reopen it.</li>
 * </ul>
 *
 * People never see a complaint they are not part of: the API answers 404,
 * the same as for a complaint that does not exist.
 */
@Service
public class HelpdeskService {

    static final String ROLE_RESIDENT = "RESIDENT";
    static final String ROLE_STAFF = "STAFF";
    static final String ROLE_WORKER = "WORKER";
    static final String ROLE_SYSTEM = "SYSTEM";
    /** Who hears about new complaints. */
    static final Set<SocietyRole> TEAM = EnumSet.of(SocietyRole.MAINTENANCE, SocietyRole.SOCIETY_ADMIN);
    /** After this many reopenings the resident must talk to the Society Admin. */
    static final int MAX_REOPENS = 3;

    private final SocietyJdbc societyJdbc;
    private final HelpdeskStore store;
    private final HelpdeskMedia media;
    private final HelpdeskCategorizer categorizer;
    private final SocietyMembershipRepository membershipRepository;
    private final UserRepository userRepository;
    private final SocietyNotifier notifier;

    public HelpdeskService(SocietyJdbc societyJdbc, HelpdeskStore store, HelpdeskMedia media,
                           HelpdeskCategorizer categorizer, SocietyMembershipRepository membershipRepository,
                           UserRepository userRepository, SocietyNotifier notifier) {
        this.societyJdbc = societyJdbc;
        this.store = store;
        this.media = media;
        this.categorizer = categorizer;
        this.membershipRepository = membershipRepository;
        this.userRepository = userRepository;
        this.notifier = notifier;
    }

    public List<HelpdeskCategoryResponse> categories() {
        SocietyContext.require();
        return store.categories(societyJdbc.current());
    }

    /** A resident files a complaint for one of their own approved flats. */
    public ComplaintDetail file(String unitPublicId, String locationType, String description, List<MultipartFile> photos) {
        CurrentSociety society = SocietyContext.require();
        SocietyMembership membership = residentMembership(society, unitPublicId);
        String text = HelpdeskRules.cleanDescription(description);
        String location = HelpdeskRules.cleanLocation(locationType);
        List<MultipartFile> clean = media.validate(photos, false);
        NamedParameterJdbcTemplate db = societyJdbc.current();
        Map<String, HelpdeskCategoryResponse> categories = store.categories(db).stream()
                .collect(Collectors.toMap(HelpdeskCategoryResponse::code, Function.identity()));

        HelpdeskCategorizer.Outcome outcome = categorizer.categorize(text, location,
                clean.isEmpty() ? null : clean.get(0), List.copyOf(categories.values()));
        LocalDateTime now = LocalDateTime.now();
        HelpdeskStatus status = outcome.sure() ? HelpdeskStatus.OPEN : HelpdeskStatus.NEEDS_CATEGORY;
        LocalDateTime dueAt = outcome.sure() ? now.plusHours(categories.get(outcome.categoryCode()).slaHours()) : null;
        String publicId = UUID.randomUUID().toString();
        NewComplaint row = new NewComplaint(publicId, membership.getUnitPublicId(), membership.getUnitLabel(), location,
                society.userId(), membership.getPublicId(), personName(society.userId()), text, status,
                outcome.categoryCode(), outcome.sure() ? "AI" : null, outcome.aiCategory(), outcome.confidence(),
                outcome.summary(), outcome.fallbackReason(), dueAt, now);

        societyJdbc.inTransaction(tx -> {
            long id = store.insertComplaint(tx, row);
            for (MultipartFile photo : clean) {
                StoredObject stored = media.store(photo, society.publicId(), publicId);
                store.insertMedia(tx, id, "BEFORE", stored, society.userId(), now);
            }
            store.insertEvent(tx, id, society.userId(), ROLE_RESIDENT, "FILED", null, status,
                    outcome.sure() ? "Category by AI: " + categories.get(outcome.categoryCode()).name() : null, now);
            return id;
        });
        ComplaintDetail filed = detail(publicId);
        notifier.notifyRoles(society.societyId(), TEAM, society.userId(), society.name() + ": new complaint "
                + filed.number() + (outcome.sure() ? " (" + filed.categoryName() + ")" : ", needs a category")
                + " at " + filed.unitLabel() + ".");
        return filed;
    }

    /** My own complaints: ACTIVE (default), RESOLVED or CLOSED (closed and cancelled). */
    public List<ComplaintSummary> mine(String group) {
        CurrentSociety society = SocietyContext.require();
        Set<HelpdeskStatus> statuses = switch (group == null ? "ACTIVE" : group.strip().toUpperCase()) {
            case "ACTIVE" -> HelpdeskStatus.ACTIVE;
            case "RESOLVED" -> EnumSet.of(HelpdeskStatus.RESOLVED);
            case "CLOSED" -> EnumSet.of(HelpdeskStatus.CLOSED, HelpdeskStatus.CANCELLED);
            default -> throw new IllegalArgumentException("group must be ACTIVE, RESOLVED or CLOSED");
        };
        return store.listFiledBy(societyJdbc.current(), society.userId(), statuses).stream()
                .map(HelpdeskService::summary).toList();
    }

    /** The owner or co-owner looks at the repairs inside their flat of the last year, also those the tenant filed. */
    public List<ComplaintSummary> ofFlat(String unitPublicId) {
        CurrentSociety society = SocietyContext.require();
        if (!ownsFlat(society, unitPublicId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only the owner of the flat can see its repairs");
        }
        return store.listOfFlat(societyJdbc.current(), unitPublicId, LocalDateTime.now().minusYears(1)).stream()
                .map(HelpdeskService::summary).toList();
    }

    private boolean ownsFlat(CurrentSociety society, String unitPublicId) {
        return unitPublicId != null && society.hasAnyRole(SocietyRole.OWNER, SocietyRole.CO_OWNER)
                && membershipRepository.findForUserInSociety(society.userId(), society.societyId(), MembershipStatus.APPROVED)
                .stream().anyMatch(m -> m.getRole().isOwnerLike() && unitPublicId.equals(m.getUnitPublicId()));
    }

    /**
     * One complaint, if the viewer filed it, is staff, is its current worker, or owns the flat it is in
     * (404 otherwise). The owner can only look.
     */
    public ComplaintDetail detail(String complaintPublicId) {
        CurrentSociety society = SocietyContext.require();
        NamedParameterJdbcTemplate db = societyJdbc.current();
        ComplaintRow c = visible(society, db, complaintPublicId);
        return toDetail(society, db, c);
    }

    /** The resident withdraws a complaint nobody is working on yet. */
    public ComplaintDetail cancel(String complaintPublicId) {
        CurrentSociety society = SocietyContext.require();
        NamedParameterJdbcTemplate db = societyJdbc.current();
        ComplaintRow c = filedByMe(society, db, complaintPublicId);
        Set<HelpdeskStatus> allowed = EnumSet.of(HelpdeskStatus.NEEDS_CATEGORY, HelpdeskStatus.OPEN);
        HelpdeskRules.requireStatus(c.status(), allowed, "cancel");
        LocalDateTime now = LocalDateTime.now();
        change(db, c, allowed, "status = 'CANCELLED', closed_at = :now, updated_at = :now",
                new MapSqlParameterSource("now", now), society.userId(), ROLE_RESIDENT, "CANCELLED",
                HelpdeskStatus.CANCELLED, null, now);
        return detail(complaintPublicId);
    }

    /** The resident who filed it closes a fixed complaint, with an optional 1-5 rating. */
    public ComplaintDetail close(String complaintPublicId, Integer rating, String comment) {
        CurrentSociety society = SocietyContext.require();
        NamedParameterJdbcTemplate db = societyJdbc.current();
        ComplaintRow c = filedByMe(society, db, complaintPublicId);
        HelpdeskRules.requireStatus(c.status(), EnumSet.of(HelpdeskStatus.RESOLVED), "close");
        if (rating != null && (rating < 1 || rating > 5)) {
            throw new IllegalArgumentException("Rating must be 1 to 5");
        }
        String cleanComment = comment == null || comment.isBlank() ? null : HelpdeskStore.truncate(comment.strip(), 500);
        LocalDateTime now = LocalDateTime.now();
        change(db, c, EnumSet.of(HelpdeskStatus.RESOLVED), "status = 'CLOSED', closed_at = :now, closed_by = 'RESIDENT', "
                        + "rating = :rating, rating_comment = :comment, updated_at = :now",
                new MapSqlParameterSource("now", now).addValue("rating", rating).addValue("comment", cleanComment),
                society.userId(), ROLE_RESIDENT, "CLOSED", HelpdeskStatus.CLOSED,
                rating == null ? null : "Rating " + rating + "/5", now);
        return detail(complaintPublicId);
    }

    /**
     * The resident says it is not fixed: back to the same worker (or the queue
     * when there is none), with a new time limit.
     */
    public ComplaintDetail reopen(String complaintPublicId, String reason) {
        CurrentSociety society = SocietyContext.require();
        NamedParameterJdbcTemplate db = societyJdbc.current();
        ComplaintRow c = filedByMe(society, db, complaintPublicId);
        HelpdeskRules.requireStatus(c.status(), EnumSet.of(HelpdeskStatus.RESOLVED), "reopen");
        if (reason == null || reason.isBlank()) {
            throw new IllegalArgumentException("Tell the team what is still wrong");
        }
        if (c.reopenCount() >= MAX_REOPENS) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "This complaint was reopened " + MAX_REOPENS + " times. Please contact the Society Admin.");
        }
        int slaHours = store.category(db, c.categoryCode()).map(HelpdeskCategoryResponse::slaHours).orElse(72);
        HelpdeskStatus to = c.workerUserId() == null ? HelpdeskStatus.OPEN : HelpdeskStatus.ASSIGNED;
        LocalDateTime now = LocalDateTime.now();
        change(db, c, EnumSet.of(HelpdeskStatus.RESOLVED), "status = :to, reopen_count = reopen_count + 1, "
                        + "resolved_at = NULL, started_at = NULL, due_at = :due, escalated_at = NULL, updated_at = :now",
                new MapSqlParameterSource("to", to.name()).addValue("due", now.plusHours(slaHours)).addValue("now", now),
                society.userId(), ROLE_RESIDENT, "REOPENED", to, HelpdeskStore.truncate(reason.strip(), 500), now);
        String message = society.name() + ": " + HelpdeskRules.number(c.id()) + " at " + c.unitLabel()
                + " was reopened by the resident.";
        if (c.workerUserId() != null) {
            notifier.notifyUser(c.workerUserId(), message);
        } else {
            notifier.notifyRoles(society.societyId(), TEAM, society.userId(), message);
        }
        return detail(complaintPublicId);
    }

    // ---- maintenance team ----

    /**
     * The queue: ACTIVE (default), ALL, or one status; {@code escalated} keeps
     * only complaints past their time limit.
     */
    public List<ComplaintSummary> queue(String status, boolean escalated) {
        CurrentSociety society = requireStaff();
        String wanted = status == null || status.isBlank() ? "ACTIVE" : status.strip().toUpperCase();
        Set<HelpdeskStatus> statuses;
        if (wanted.equals("ACTIVE")) {
            statuses = HelpdeskStatus.ACTIVE;
        } else if (wanted.equals("ALL")) {
            statuses = EnumSet.allOf(HelpdeskStatus.class);
        } else {
            try {
                statuses = EnumSet.of(HelpdeskStatus.valueOf(wanted));
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException("Unknown status " + status);
            }
        }
        return store.listByStatus(societyJdbc.current(), statuses, escalated).stream()
                .map(HelpdeskService::summary).toList();
    }

    /** The team picks or corrects the category; the time limit then counts from filing. */
    public ComplaintDetail setCategory(String complaintPublicId, String categoryCode) {
        CurrentSociety society = requireStaff();
        NamedParameterJdbcTemplate db = societyJdbc.current();
        ComplaintRow c = store.findByPublicId(db, complaintPublicId).orElseThrow(HelpdeskService::notFound);
        Set<HelpdeskStatus> allowed = EnumSet.of(HelpdeskStatus.NEEDS_CATEGORY, HelpdeskStatus.OPEN, HelpdeskStatus.ASSIGNED);
        HelpdeskRules.requireStatus(c.status(), allowed, "change the category of");
        String code = categoryCode == null ? "" : categoryCode.strip().toUpperCase();
        HelpdeskCategoryResponse category = store.category(db, code)
                .orElseThrow(() -> new IllegalArgumentException("Unknown category " + categoryCode));
        HelpdeskStatus to = c.status() == HelpdeskStatus.NEEDS_CATEGORY ? HelpdeskStatus.OPEN : c.status();
        LocalDateTime now = LocalDateTime.now();
        change(db, c, EnumSet.of(c.status()), "status = :to, category_code = :code, category_source = 'STAFF', "
                        + "due_at = :due, updated_at = :now",
                new MapSqlParameterSource("to", to.name()).addValue("code", category.code())
                        .addValue("due", c.createdAt().plusHours(category.slaHours())).addValue("now", now),
                society.userId(), ROLE_STAFF, "CATEGORY_SET", to, category.name(), now);
        return detail(complaintPublicId);
    }

    /** Every approved worker with trades and open jobs (maintenance team and Society Admin). */
    public List<WorkerOption> workers() {
        CurrentSociety society = requireStaff();
        return HelpdeskRules.rankWorkers(workerCandidates(society, societyJdbc.current()), null);
    }

    /** Workers for one complaint: its trade first, fewest open jobs first, one suggested. */
    public List<WorkerOption> workersFor(String complaintPublicId) {
        CurrentSociety society = requireStaff();
        NamedParameterJdbcTemplate db = societyJdbc.current();
        ComplaintRow c = store.findByPublicId(db, complaintPublicId).orElseThrow(HelpdeskService::notFound);
        return HelpdeskRules.rankWorkers(workerCandidates(society, db), c.categoryCode());
    }

    /** Gives the job to an approved worker of this society (also to reassign it). */
    public ComplaintDetail assign(String complaintPublicId, String workerMembershipId) {
        CurrentSociety society = requireStaff();
        NamedParameterJdbcTemplate db = societyJdbc.current();
        ComplaintRow c = store.findByPublicId(db, complaintPublicId).orElseThrow(HelpdeskService::notFound);
        Set<HelpdeskStatus> allowed = EnumSet.of(HelpdeskStatus.OPEN, HelpdeskStatus.ASSIGNED, HelpdeskStatus.IN_PROGRESS);
        HelpdeskRules.requireStatus(c.status(), allowed, "assign");
        SocietyMembership worker = approvedWorkers(society).stream()
                .filter(m -> m.getPublicId().equals(workerMembershipId))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Choose a worker of this society"));
        if (worker.getPublicId().equals(c.workerMembershipId()) && c.status() != HelpdeskStatus.OPEN) {
            return detail(complaintPublicId);
        }
        String name = HelpdeskStore.truncate(worker.getUser().getFullName() == null ? "Worker"
                : worker.getUser().getFullName(), 120);
        LocalDateTime now = LocalDateTime.now();
        change(db, c, EnumSet.of(c.status()), "status = 'ASSIGNED', assigned_worker_membership_id = :m, "
                        + "assigned_worker_user_id = :u, assigned_worker_name = :name, assigned_by_user_id = :by, "
                        + "assigned_at = :now, started_at = NULL, updated_at = :now",
                new MapSqlParameterSource("m", worker.getPublicId()).addValue("u", worker.getUser().getUserId())
                        .addValue("name", name).addValue("by", society.userId()).addValue("now", now),
                society.userId(), ROLE_STAFF, c.workerMembershipId() == null ? "ASSIGNED" : "REASSIGNED",
                HelpdeskStatus.ASSIGNED, name, now);
        String number = HelpdeskRules.number(c.id());
        notifier.notifyUser(worker.getUser().getUserId(), society.name() + ": new job " + number + " at "
                + c.unitLabel() + (c.categoryName() == null ? "" : " (" + c.categoryName() + ")") + ".");
        if (c.workerUserId() != null && !c.workerUserId().equals(worker.getUser().getUserId())) {
            notifier.notifyUser(c.workerUserId(), society.name() + ": " + number + " was given to another worker.");
        }
        notifier.notifyUser(c.raisedByUserId(), society.name() + ": " + number + " is assigned to " + name + ".");
        return detail(complaintPublicId);
    }

    /** Society Admin sets which categories a worker handles. */
    public WorkerOption setTrades(String workerMembershipId, List<String> categoryCodes) {
        CurrentSociety society = SocietyContext.require();
        if (!society.hasRole(SocietyRole.SOCIETY_ADMIN)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only the Society Admin can do this");
        }
        SocietyMembership worker = approvedWorkers(society).stream()
                .filter(m -> m.getPublicId().equals(workerMembershipId))
                .findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Worker not found"));
        NamedParameterJdbcTemplate db = societyJdbc.current();
        Set<String> known = new LinkedHashSet<>();
        store.categories(db).forEach(cat -> known.add(cat.code()));
        Set<String> codes = new LinkedHashSet<>();
        for (String raw : categoryCodes == null ? List.<String>of() : categoryCodes) {
            String code = raw == null ? "" : raw.strip().toUpperCase();
            if (!known.contains(code)) {
                throw new IllegalArgumentException("Unknown category " + raw);
            }
            codes.add(code);
        }
        societyJdbc.inTransaction(tx -> {
            store.replaceTrades(tx, worker.getPublicId(), codes);
            return null;
        });
        return workers().stream().filter(w -> w.membershipId().equals(worker.getPublicId())).findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Worker not found"));
    }

    private List<HelpdeskRules.WorkerCandidate> workerCandidates(CurrentSociety society, NamedParameterJdbcTemplate db) {
        Map<String, List<String>> trades = store.trades(db);
        Map<String, List<String>> tradeNames = store.tradeNames(db);
        Map<String, Integer> jobs = store.openJobCounts(db);
        List<HelpdeskRules.WorkerCandidate> candidates = new ArrayList<>();
        for (SocietyMembership m : approvedWorkers(society)) {
            candidates.add(new HelpdeskRules.WorkerCandidate(m.getPublicId(), m.getUser().getFullName(),
                    trades.getOrDefault(m.getPublicId(), List.of()), tradeNames.getOrDefault(m.getPublicId(), List.of()),
                    jobs.getOrDefault(m.getPublicId(), 0)));
        }
        return candidates;
    }

    private List<SocietyMembership> approvedWorkers(CurrentSociety society) {
        return membershipRepository.findInSociety(society.societyId(), MembershipStatus.APPROVED).stream()
                .filter(m -> m.getRole() == SocietyRole.WORKER)
                .toList();
    }

    private static CurrentSociety requireStaff() {
        CurrentSociety society = SocietyContext.require();
        if (!HelpdeskRules.isStaff(society.roles())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only the maintenance team or Society Admin can do this");
        }
        return society;
    }

    // ---- workers ----

    /** My jobs: TODO (default: assigned or in progress) or DONE (resolved or closed). */
    public List<ComplaintSummary> jobs(String group) {
        CurrentSociety society = requireWorker();
        Set<HelpdeskStatus> statuses = switch (group == null ? "TODO" : group.strip().toUpperCase()) {
            case "TODO" -> HelpdeskStatus.WITH_WORKER;
            case "DONE" -> EnumSet.of(HelpdeskStatus.RESOLVED, HelpdeskStatus.CLOSED);
            default -> throw new IllegalArgumentException("group must be TODO or DONE");
        };
        return store.listForWorker(societyJdbc.current(), society.userId(), statuses).stream()
                .map(HelpdeskService::summary).toList();
    }

    /** The worker starts the job. */
    public ComplaintDetail start(String complaintPublicId) {
        CurrentSociety society = requireWorker();
        NamedParameterJdbcTemplate db = societyJdbc.current();
        ComplaintRow c = myJob(society, db, complaintPublicId);
        HelpdeskRules.requireStatus(c.status(), EnumSet.of(HelpdeskStatus.ASSIGNED), "start");
        LocalDateTime now = LocalDateTime.now();
        change(db, c, EnumSet.of(HelpdeskStatus.ASSIGNED), "status = 'IN_PROGRESS', started_at = :now, updated_at = :now",
                new MapSqlParameterSource("now", now), society.userId(), ROLE_WORKER, "STARTED",
                HelpdeskStatus.IN_PROGRESS, null, now);
        return detail(complaintPublicId);
    }

    /** The worker marks the job fixed: at least one after photo, an optional note. */
    public ComplaintDetail resolve(String complaintPublicId, String note, List<MultipartFile> photos) {
        CurrentSociety society = requireWorker();
        NamedParameterJdbcTemplate db = societyJdbc.current();
        ComplaintRow c = myJob(society, db, complaintPublicId);
        HelpdeskRules.requireStatus(c.status(), HelpdeskStatus.WITH_WORKER, "mark as fixed");
        String cleanNote = note == null || note.isBlank() ? null : note.strip();
        if (cleanNote != null && cleanNote.length() > 1000) {
            throw new IllegalArgumentException("Note is too long (at most 1000 characters)");
        }
        List<MultipartFile> clean = media.validate(photos, true);
        LocalDateTime now = LocalDateTime.now();
        societyJdbc.inTransaction(tx -> {
            if (!store.update(tx, c.id(), EnumSet.of(c.status()), "status = 'RESOLVED', resolved_at = :now, "
                            + "resolution_note = :note, started_at = COALESCE(started_at, :now), updated_at = :now",
                    new MapSqlParameterSource("now", now).addValue("note", cleanNote))) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "This complaint was just changed by someone else. Refresh and try again.");
            }
            for (MultipartFile photo : clean) {
                StoredObject stored = media.store(photo, society.publicId(), c.publicId());
                store.insertMedia(tx, c.id(), "AFTER", stored, society.userId(), now);
            }
            store.insertEvent(tx, c.id(), society.userId(), ROLE_WORKER, "RESOLVED", c.status(),
                    HelpdeskStatus.RESOLVED, cleanNote, now);
            return null;
        });
        notifier.notifyUser(c.raisedByUserId(), society.name() + ": " + HelpdeskRules.number(c.id())
                + " is fixed. Please check it and close it, or reopen it if it is not fixed.");
        return detail(complaintPublicId);
    }

    private ComplaintRow myJob(CurrentSociety society, NamedParameterJdbcTemplate db, String complaintPublicId) {
        ComplaintRow c = store.findByPublicId(db, complaintPublicId).orElseThrow(HelpdeskService::notFound);
        if (!society.userId().equals(c.workerUserId())) {
            throw notFound();
        }
        return c;
    }

    private static CurrentSociety requireWorker() {
        CurrentSociety society = SocietyContext.require();
        if (!society.hasRole(SocietyRole.WORKER)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only workers can do this");
        }
        return society;
    }

    // ---- shared helpers ----

    /** Runs a guarded update and records the history line; 409 when someone else changed it first. */
    void change(NamedParameterJdbcTemplate db, ComplaintRow c, Set<HelpdeskStatus> expected, String setClause,
                MapSqlParameterSource params, Long actorUserId, String actorRole, String eventType,
                HelpdeskStatus to, String note, LocalDateTime now) {
        societyJdbc.inTransaction(tx -> {
            if (!store.update(tx, c.id(), expected, setClause, params)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "This complaint was just changed by someone else. Refresh and try again.");
            }
            store.insertEvent(tx, c.id(), actorUserId, actorRole, eventType, c.status(), to, note, now);
            return null;
        });
    }

    ComplaintRow visible(CurrentSociety society, NamedParameterJdbcTemplate db, String complaintPublicId) {
        ComplaintRow c = store.findByPublicId(db, complaintPublicId).orElseThrow(HelpdeskService::notFound);
        boolean mine = c.raisedByUserId() == society.userId();
        boolean worker = society.userId().equals(c.workerUserId()) && society.hasRole(SocietyRole.WORKER);
        boolean owner = "FLAT".equals(c.locationType()) && ownsFlat(society, c.unitPublicId());
        if (!mine && !worker && !owner && !HelpdeskRules.isStaff(society.roles())) {
            throw notFound();
        }
        return c;
    }

    ComplaintRow filedByMe(CurrentSociety society, NamedParameterJdbcTemplate db, String complaintPublicId) {
        ComplaintRow c = store.findByPublicId(db, complaintPublicId).orElseThrow(HelpdeskService::notFound);
        if (c.raisedByUserId() != society.userId()) {
            if (HelpdeskRules.isStaff(society.roles())) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only the person who filed it can do this");
            }
            throw notFound();
        }
        return c;
    }

    ComplaintDetail toDetail(CurrentSociety society, NamedParameterJdbcTemplate db, ComplaintRow c) {
        boolean staff = HelpdeskRules.isStaff(society.roles());
        boolean mine = c.raisedByUserId() == society.userId();
        boolean worker = society.userId().equals(c.workerUserId());
        List<MediaItem> photos = store.media(db, c.id()).stream()
                .map(m -> new MediaItem(m.kind(), media.url(m.storageKey()))).toList();
        return new ComplaintDetail(c.publicId(), HelpdeskRules.number(c.id()), c.status().name(), c.categoryCode(),
                c.categoryName(), c.categorySource(), c.aiConfidence(), staff ? c.aiSummary() : null, c.unitLabel(),
                c.locationType(), c.description(), staff ? c.raisedByName() : null,
                staff ? c.workerMembershipId() : null, c.workerName(), c.resolutionNote(), c.rating(),
                mine || staff ? c.ratingComment() : null, c.reopenCount(), c.escalatedAt() != null, c.createdAt(),
                c.dueAt(), c.resolvedAt(), c.closedAt(), c.closedBy(), photos, store.events(db, c.id()),
                HelpdeskRules.actionsFor(c.status(), mine, worker, society.roles()));
    }

    static ComplaintSummary summary(ComplaintRow c) {
        return new ComplaintSummary(c.publicId(), HelpdeskRules.number(c.id()), c.status().name(), c.categoryCode(),
                c.categoryName(), c.unitLabel(), c.locationType(), HelpdeskRules.title(c.description()),
                c.workerName(), c.escalatedAt() != null, c.createdAt(), c.dueAt());
    }

    private SocietyMembership residentMembership(CurrentSociety society, String unitPublicId) {
        if (unitPublicId == null || unitPublicId.isBlank()) {
            throw new IllegalArgumentException("Choose your flat");
        }
        return membershipRepository.findForUserInSociety(society.userId(), society.societyId(), MembershipStatus.APPROVED)
                .stream()
                .filter(m -> m.getRole().isResident() && unitPublicId.equals(m.getUnitPublicId()))
                .findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN,
                        "You can only file complaints for your own approved flat"));
    }

    String personName(Long userId) {
        return userRepository.findById(userId).map(User::getFullName)
                .map(n -> HelpdeskStore.truncate(n, 120)).orElse("Member");
    }

    static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Complaint not found");
    }
}
