package com.jannetai.backend.society.community;

import com.jannetai.backend.client.ai.AiModerationResult;
import com.jannetai.backend.client.ai.AiServiceClient;
import com.jannetai.backend.society.SocietyAlerts;
import com.jannetai.backend.society.SocietyContext;
import com.jannetai.backend.society.SocietyContext.CurrentSociety;
import com.jannetai.backend.society.SocietyJdbc;
import com.jannetai.backend.society.audit.SocietyAudit;
import com.jannetai.backend.society.audit.SocietyRateLimiter;
import com.jannetai.backend.society.community.CommunityStore.CommentRow;
import com.jannetai.backend.society.community.CommunityStore.NoticeRow;
import com.jannetai.backend.society.community.CommunityStore.OptionRow;
import com.jannetai.backend.society.community.CommunityStore.PostRow;
import com.jannetai.backend.society.community.dto.CommunityDtos.BoardSettings;
import com.jannetai.backend.society.community.dto.CommunityDtos.CommentResponse;
import com.jannetai.backend.society.community.dto.CommunityDtos.CreatePostRequest;
import com.jannetai.backend.society.community.dto.CommunityDtos.NoticeResponse;
import com.jannetai.backend.society.community.dto.CommunityDtos.OptionResponse;
import com.jannetai.backend.society.community.dto.CommunityDtos.PostDetailResponse;
import com.jannetai.backend.society.community.dto.CommunityDtos.PostResponse;
import com.jannetai.backend.society.community.dto.CommunityDtos.ReviewResponse;
import com.jannetai.backend.society.entity.SocietyMembership;
import com.jannetai.backend.society.entity.SocietyRole;
import com.jannetai.backend.society.gate.GateAccess;
import com.jannetai.backend.society.gate.GateRules;
import com.jannetai.backend.society.workforce.WorkforceStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The community board that replaces the society WhatsApp group.
 *
 * <ul>
 *   <li>NOTICE: Society Admin only, every member is alerted, can be pinned.</li>
 *   <li>POST: any approved member, with comments.</li>
 *   <li>POLL: any approved member, 2 to 6 options, one vote per member (can be changed until it closes).</li>
 *   <li>EVENT: Society Admin only, every member is alerted and can say "I will come"; only the number is shown.</li>
 * </ul>
 * The Society Admin can make every post and poll of members wait for approval, and can keep polls to themselves.
 * Posts and comments from members are checked by ai-service (abuse, threats, spam, ID numbers). A flagged one is
 * HELD: only its author and the Society Admin see it until the Society Admin approves or hides it. When ai-service
 * cannot be reached the post is shown (a board must keep working); the Society Admin can still hide it.
 */
@Service
public class CommunityService {

    private static final Logger log = LoggerFactory.getLogger(CommunityService.class);

    static final Set<String> KINDS = Set.of("POST", "POLL", "NOTICE", "EVENT");
    /** Only the Society Admin makes these; everybody is told. */
    private static final Set<String> OFFICIAL = Set.of("NOTICE", "EVENT");
    static final String APPROVE_EVERY_POST = "community.approve_every_post";
    static final String RESIDENT_POLLS = "community.resident_polls";
    static final String WAITS = "Every post needs approval";
    static final int PAGE = 30;
    static final int DEFAULT_POLL_DAYS = 3;

    private final SocietyJdbc societyJdbc;
    private final CommunityStore store;
    private final GateAccess access;
    private final AiServiceClient aiServiceClient;
    private final SocietyAlerts alerts;
    private final SocietyAudit audit;
    private final SocietyRateLimiter rateLimiter;
    private final WorkforceStore settings;

    public CommunityService(SocietyJdbc societyJdbc, CommunityStore store, GateAccess access,
                            AiServiceClient aiServiceClient, SocietyAlerts alerts, SocietyAudit audit,
                            SocietyRateLimiter rateLimiter, WorkforceStore settings) {
        this.societyJdbc = societyJdbc;
        this.store = store;
        this.access = access;
        this.aiServiceClient = aiServiceClient;
        this.alerts = alerts;
        this.audit = audit;
        this.rateLimiter = rateLimiter;
        this.settings = settings;
    }

    // ----- reading -----

    public List<PostResponse> feed(String kind, Integer page) {
        CurrentSociety society = SocietyContext.require();
        String cleanKind = kind == null || kind.isBlank() ? null : cleanKind(kind);
        int p = page == null || page < 0 ? 0 : Math.min(page, 1000);
        NamedParameterJdbcTemplate db = societyJdbc.current();
        List<PostRow> rows = store.feed(db, cleanKind, society.userId(), isAdmin(society), p * PAGE, PAGE);
        return toResponses(society, db, rows);
    }

    public PostDetailResponse detail(String postId) {
        CurrentSociety society = SocietyContext.require();
        NamedParameterJdbcTemplate db = societyJdbc.current();
        PostRow post = visiblePost(society, db, postId);
        boolean admin = isAdmin(society);
        store.seen(db, List.of(postId), society.userId(), LocalDateTime.now());
        List<CommentResponse> comments = store.comments(db, post.id()).stream()
                .filter(c -> "VISIBLE".equals(c.status()) || admin || c.authorUserId() == society.userId())
                .map(c -> toComment(society, c))
                .toList();
        return new PostDetailResponse(toResponses(society, db, List.of(post)).get(0), comments);
    }

    /** Society Admin: what waits for approval, oldest first. */
    public ReviewResponse review() {
        CurrentSociety society = access.requireAdmin();
        NamedParameterJdbcTemplate db = societyJdbc.current();
        return new ReviewResponse(toResponses(society, db, store.held(db, 100)),
                store.heldComments(db, 100).stream().map(c -> toComment(society, c)).toList());
    }

    public BoardSettings settings() {
        SocietyContext.require();
        return settings(societyJdbc.current());
    }

    public BoardSettings changeSettings(BoardSettings wanted) {
        CurrentSociety society = access.requireAdmin();
        NamedParameterJdbcTemplate db = societyJdbc.current();
        BoardSettings before = settings(db);
        settings.putSetting(db, APPROVE_EVERY_POST, wanted.approveEveryPost() ? "1" : "0", society.userId());
        settings.putSetting(db, RESIDENT_POLLS, wanted.residentPolls() ? "1" : "0", society.userId());
        if (!before.equals(wanted)) {
            audit.record("BOARD_SETTINGS", "SOCIETY", society.publicId(), "Approve every post: "
                    + (wanted.approveEveryPost() ? "on" : "off") + ", polls by residents: "
                    + (wanted.residentPolls() ? "on" : "off"));
        }
        return wanted;
    }

    private BoardSettings settings(NamedParameterJdbcTemplate db) {
        return new BoardSettings(settings.setting(db, APPROVE_EVERY_POST).filter("1"::equals).isPresent(),
                settings.setting(db, RESIDENT_POLLS).filter("0"::equals).isEmpty());
    }

    // ----- writing -----

    public PostResponse create(CreatePostRequest request) {
        CurrentSociety society = SocietyContext.require();
        String cleanKind = cleanKind(request.kind());
        boolean admin = isAdmin(society);
        boolean official = OFFICIAL.contains(cleanKind);
        if (official && !admin) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "NOTICE".equals(cleanKind)
                    ? "Only the Society Admin can post a notice" : "Only the Society Admin can post an event");
        }
        NamedParameterJdbcTemplate db = societyJdbc.current();
        BoardSettings board = settings(db);
        if ("POLL".equals(cleanKind) && !admin && !board.residentPolls()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only the Society Admin can start a poll here");
        }
        String cleanTitle = GateRules.optional(request.title(), 140, "Title");
        String cleanBody = GateRules.optional(request.body(), 2000, "Text");
        List<String> cleanOptions = List.of();
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime closes = null;
        LocalDateTime eventAt = null;
        String eventPlace = null;
        switch (cleanKind) {
            case "POLL" -> {
                if (cleanTitle == null) {
                    throw new IllegalArgumentException("Write the poll question");
                }
                cleanOptions = cleanOptions(request.options());
                closes = request.closesAt() == null ? now.plusDays(DEFAULT_POLL_DAYS) : request.closesAt();
                if (closes.isBefore(now.plusMinutes(59)) || closes.isAfter(now.plusDays(30))) {
                    throw new IllegalArgumentException("A poll closes between 1 hour and 30 days from now");
                }
            }
            case "NOTICE" -> {
                if (cleanTitle == null || cleanBody == null) {
                    throw new IllegalArgumentException("A notice needs a title and text");
                }
            }
            case "EVENT" -> {
                if (cleanTitle == null) {
                    throw new IllegalArgumentException("Write the name of the event");
                }
                eventAt = request.eventAt();
                eventPlace = GateRules.optional(request.eventPlace(), 120, "Place");
                if (eventAt == null || !eventAt.isAfter(now) || eventAt.isAfter(now.plusYears(1))) {
                    throw new IllegalArgumentException("Choose a date and time within the next year");
                }
            }
            default -> {
                if (cleanBody == null) {
                    throw new IllegalArgumentException("Write something to post");
                }
            }
        }
        rateLimiter.check(SocietyRateLimiter.Action.POST);

        String status = "VISIBLE";
        String reason = null;
        if (!official) {
            AiModerationResult check = check(join(cleanTitle, cleanBody, String.join("\n", cleanOptions)));
            if (check != null && check.hold()) {
                status = "HELD";
                reason = GateRules.truncate(check.note() == null ? "Held by the check" : check.note(), 200);
            } else if (!admin && board.approveEveryPost()) {
                status = "HELD";
                reason = WAITS;
            }
        }
        String name = access.personName(society.userId());
        String unit = myUnitLabel(society);
        PostRow row = new PostRow(0, UUID.randomUUID().toString(), cleanKind, cleanTitle,
                cleanBody == null ? "" : cleanBody, society.userId(), name, unit, status, reason,
                "NOTICE".equals(cleanKind), closes, eventAt, eventPlace, 0, now);
        long postId = store.insertPost(db, row);
        for (int i = 0; i < cleanOptions.size(); i++) {
            store.insertOption(db, postId, i + 1, cleanOptions.get(i));
        }
        if (official) {
            alerts.alertRoles(society.societyId(), EnumSet.allOf(SocietyRole.class), society.userId(),
                    society.name() + ("NOTICE".equals(cleanKind) ? ": notice" : ": event"), cleanTitle);
            audit.record(cleanKind + "_POSTED", "POST", row.publicId(), cleanTitle);
        } else if ("HELD".equals(status)) {
            alerts.alertRoles(society.societyId(), Set.of(SocietyRole.SOCIETY_ADMIN), society.userId(),
                    society.name() + ": post to review", name + "'s post is waiting for your review. " + reason);
        }
        return toResponses(society, db, List.of(store.post(db, row.publicId()).orElseThrow())).get(0);
    }

    public PostResponse vote(String postId, Long optionId) {
        CurrentSociety society = SocietyContext.require();
        NamedParameterJdbcTemplate db = societyJdbc.current();
        PostRow post = visiblePost(society, db, postId);
        if (!"POLL".equals(post.kind()) || !"VISIBLE".equals(post.status())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This is not an open poll");
        }
        if (post.pollClosesAt() == null || !LocalDateTime.now().isBefore(post.pollClosesAt())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This poll has closed");
        }
        List<OptionRow> options = store.options(db, List.of(post.id())).getOrDefault(post.id(), List.of());
        if (optionId == null || options.stream().noneMatch(o -> o.id() == optionId)) {
            throw new IllegalArgumentException("Choose one of the poll's options");
        }
        store.vote(db, post.id(), society.userId(), optionId);
        return toResponses(society, db, List.of(post)).get(0);
    }

    /** "I will come" to an event, until it starts. */
    public PostResponse coming(String postId, Boolean coming) {
        CurrentSociety society = SocietyContext.require();
        NamedParameterJdbcTemplate db = societyJdbc.current();
        PostRow post = visiblePost(society, db, postId);
        if (post.eventAt() == null || !"VISIBLE".equals(post.status())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This is not an event");
        }
        if (!LocalDateTime.now().isBefore(post.eventAt())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This event has already started");
        }
        store.setComing(db, post.id(), society.userId(), coming == null || coming);
        return toResponses(society, db, List.of(post)).get(0);
    }

    public CommentResponse comment(String postId, String body) {
        CurrentSociety society = SocietyContext.require();
        String text = GateRules.optional(body, 500, "Comment");
        if (text == null) {
            throw new IllegalArgumentException("Write a comment");
        }
        NamedParameterJdbcTemplate db = societyJdbc.current();
        PostRow post = visiblePost(society, db, postId);
        if (!"VISIBLE".equals(post.status())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Comments open when the post is shown to everyone");
        }
        rateLimiter.check(SocietyRateLimiter.Action.COMMENT);
        AiModerationResult check = check(text);
        String status = check != null && check.hold() ? "HELD" : "VISIBLE";
        String name = access.personName(society.userId());
        CommentRow row = new CommentRow(0, UUID.randomUUID().toString(), post.id(), society.userId(), name,
                myUnitLabel(society), text, status, LocalDateTime.now());
        store.insertComment(db, row);
        store.refreshCommentCount(db, post.id());
        if ("VISIBLE".equals(status) && post.authorUserId() != society.userId()) {
            alerts.alertUser(post.authorUserId(), society.name() + ": new comment",
                    name + " commented on \"" + GateRules.truncate(title(post), 60) + "\".");
        } else if ("HELD".equals(status)) {
            alerts.alertRoles(society.societyId(), Set.of(SocietyRole.SOCIETY_ADMIN), society.userId(),
                    society.name() + ": comment to review", name + "'s comment is waiting for your review.");
        }
        return toComment(society, store.comment(db, row.publicId()).orElseThrow());
    }

    public void deletePost(String postId) {
        CurrentSociety society = SocietyContext.require();
        NamedParameterJdbcTemplate db = societyJdbc.current();
        PostRow post = visiblePost(society, db, postId);
        boolean mine = post.authorUserId() == society.userId();
        if (!mine && !isAdmin(society)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only the author or the Society Admin can delete this");
        }
        store.updatePost(db, post.id(), Set.of("VISIBLE", "HELD", "PLANNED"), "status = 'DELETED', pinned = 0",
                new MapSqlParameterSource());
        if (!mine) {
            audit.record("POST_DELETED", "POST", post.publicId(), "Deleted " + kindWord(post) + " by "
                    + post.authorName() + ": " + GateRules.truncate(title(post), 120));
        }
    }

    public PostResponse pin(String postId, Boolean pinned) {
        CurrentSociety society = access.requireAdmin();
        NamedParameterJdbcTemplate db = societyJdbc.current();
        PostRow post = visiblePost(society, db, postId);
        boolean pin = pinned == null || pinned;
        if (!store.updatePost(db, post.id(), Set.of("VISIBLE"), "pinned = :pin",
                new MapSqlParameterSource("pin", pin))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only a post shown to everyone can be pinned");
        }
        audit.record(pin ? "POST_PINNED" : "POST_UNPINNED", "POST", post.publicId(), GateRules.truncate(title(post), 120));
        return toResponses(society, db, List.of(store.post(db, postId).orElseThrow())).get(0);
    }

    /** Society Admin: APPROVE shows a held post; HIDE takes a shown or held post off the board. */
    public PostResponse moderatePost(String postId, String action) {
        CurrentSociety society = access.requireAdmin();
        NamedParameterJdbcTemplate db = societyJdbc.current();
        PostRow post = visiblePost(society, db, postId);
        String a = cleanAction(action);
        boolean ok = "APPROVE".equals(a)
                ? store.updatePost(db, post.id(), Set.of("HELD"), "status = 'VISIBLE', moderation_reason = NULL",
                new MapSqlParameterSource())
                : store.updatePost(db, post.id(), Set.of("VISIBLE", "HELD"), "status = 'HIDDEN', pinned = 0",
                new MapSqlParameterSource());
        if (!ok) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This post has already changed");
        }
        audit.record("APPROVE".equals(a) ? "POST_APPROVED" : "POST_HIDDEN", "POST", post.publicId(),
                kindWord(post) + " by " + post.authorName() + ": " + GateRules.truncate(title(post), 120));
        if (post.authorUserId() != society.userId()) {
            alerts.alertUser(post.authorUserId(), society.name() + ": community board", "APPROVE".equals(a)
                    ? "Your post is now shown to everyone."
                    : "The Society Admin removed your post from the board.");
        }
        return toResponses(society, db, List.of(store.post(db, postId).orElseThrow())).get(0);
    }

    public void deleteComment(String commentId) {
        CurrentSociety society = SocietyContext.require();
        NamedParameterJdbcTemplate db = societyJdbc.current();
        CommentRow c = store.comment(db, commentId).filter(x -> !"DELETED".equals(x.status()))
                .orElseThrow(CommunityService::commentNotFound);
        boolean mine = c.authorUserId() == society.userId();
        if (!mine && !isAdmin(society)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only the author or the Society Admin can delete this");
        }
        store.updateComment(db, c.id(), Set.of("VISIBLE", "HELD", "HIDDEN"), "DELETED");
        store.refreshCommentCount(db, c.postId());
        if (!mine) {
            audit.record("COMMENT_DELETED", "COMMENT", c.publicId(), "By " + c.authorName() + ": "
                    + GateRules.truncate(c.body(), 120));
        }
    }

    public CommentResponse moderateComment(String commentId, String action) {
        CurrentSociety society = access.requireAdmin();
        NamedParameterJdbcTemplate db = societyJdbc.current();
        CommentRow c = store.comment(db, commentId).filter(x -> !"DELETED".equals(x.status()))
                .orElseThrow(CommunityService::commentNotFound);
        String a = cleanAction(action);
        boolean ok = "APPROVE".equals(a)
                ? store.updateComment(db, c.id(), Set.of("HELD"), "VISIBLE")
                : store.updateComment(db, c.id(), Set.of("VISIBLE", "HELD"), "HIDDEN");
        if (!ok) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This comment has already changed");
        }
        store.refreshCommentCount(db, c.postId());
        audit.record("APPROVE".equals(a) ? "COMMENT_APPROVED" : "COMMENT_HIDDEN", "COMMENT", c.publicId(),
                "By " + c.authorName() + ": " + GateRules.truncate(c.body(), 120));
        return toComment(society, store.comment(db, commentId).orElseThrow());
    }

    // ----- helpers -----

    /** ai-service's check, or null when it could not be asked (the text is then shown). */
    AiModerationResult check(String text) {
        try {
            return aiServiceClient.moderateText(GateRules.truncate(text, 2600));
        } catch (RuntimeException ex) {
            log.warn("Community check unavailable, text shown without it: {}", ex.getMessage());
            return null;
        }
    }

    /** A post the person may see: VISIBLE, or HELD when it is theirs or they are the Society Admin. 404 otherwise. */
    PostRow visiblePost(CurrentSociety society, NamedParameterJdbcTemplate db, String postId) {
        PostRow post = store.post(db, postId).orElseThrow(CommunityService::postNotFound);
        boolean ok = "VISIBLE".equals(post.status()) && (isAdmin(society) || !store.hiddenFrom(db, post.id(), society.userId()))
                || "PLANNED".equals(post.status()) && isAdmin(society)
                || ("HELD".equals(post.status()) && (post.authorUserId() == society.userId() || isAdmin(society)));
        if (!ok) {
            throw postNotFound();
        }
        return post;
    }

    List<PostResponse> toResponses(CurrentSociety society, NamedParameterJdbcTemplate db, List<PostRow> rows) {
        List<Long> polls = rows.stream().filter(r -> "POLL".equals(r.kind())).map(PostRow::id).toList();
        Map<Long, List<OptionRow>> options = store.options(db, polls);
        Map<Long, Integer> votes = store.voteCounts(db, polls);
        Map<Long, Long> mine = store.myVotes(db, polls, society.userId());
        List<Long> events = rows.stream().filter(r -> r.eventAt() != null).map(PostRow::id).toList();
        Map<Long, Integer> guests = store.guestCounts(db, events);
        Map<Long, NoticeRow> notices = store.notices(db,
                rows.stream().filter(r -> "NOTICE".equals(r.kind())).map(PostRow::id).toList());
        Set<Long> myEvents = store.myEvents(db, events, society.userId());
        boolean admin = isAdmin(society);
        LocalDateTime now = LocalDateTime.now();
        List<PostResponse> out = new ArrayList<>();
        for (PostRow r : rows) {
            List<OptionRow> opts = options.getOrDefault(r.id(), List.of());
            int total = opts.stream().mapToInt(o -> votes.getOrDefault(o.id(), 0)).sum();
            List<OptionResponse> optionResponses = opts.stream().map(o -> {
                int n = votes.getOrDefault(o.id(), 0);
                return new OptionResponse(o.id(), o.label(), n, total == 0 ? 0 : Math.round(n * 100f / total));
            }).toList();
            boolean own = r.authorUserId() == society.userId();
            out.add(new PostResponse(r.publicId(), r.kind(), r.title(), r.body(), r.authorName(), r.authorUnitLabel(),
                    r.status(), own || admin ? r.moderationReason() : null, r.pinned(), r.createdAt(), r.pollClosesAt(),
                    "POLL".equals(r.kind()) && r.pollClosesAt() != null && now.isBefore(r.pollClosesAt())
                            && "VISIBLE".equals(r.status()),
                    optionResponses, total, mine.get(r.id()), r.eventAt(), r.eventPlace(),
                    guests.getOrDefault(r.id(), 0), myEvents.contains(r.id()),
                    r.eventAt() != null && now.isBefore(r.eventAt()) && "VISIBLE".equals(r.status()), r.commentCount(), own, own || admin,
                    admin && "VISIBLE".equals(r.status()), admin, notice(notices.get(r.id()), admin)));
        }
        return out;
    }

    /** Who got it and how many opened it is only for the Society Admin. */
    private static NoticeResponse notice(NoticeRow n, boolean admin) {
        return n == null ? null : new NoticeResponse(n.urgent(), n.fileName(), admin ? n.audience() : null,
                admin ? n.label() : null, admin ? n.sendAt() : null, admin ? n.people() : 0, admin ? n.seen() : 0);
    }

    private CommentResponse toComment(CurrentSociety society, CommentRow c) {
        boolean own = c.authorUserId() == society.userId();
        boolean admin = isAdmin(society);
        return new CommentResponse(c.publicId(), c.authorName(), c.authorUnitLabel(), c.body(), c.status(),
                c.createdAt(), own, own || admin, admin);
    }

    private String myUnitLabel(CurrentSociety society) {
        return access.myFlats(society).stream().map(SocietyMembership::getUnitLabel).findFirst().orElse(null);
    }

    static List<String> cleanOptions(List<String> options) {
        List<String> clean = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        if (options != null) {
            for (String o : options) {
                String t = GateRules.optional(o, 80, "Option");
                if (t != null && seen.add(t.toLowerCase(Locale.ROOT))) {
                    clean.add(t);
                }
            }
        }
        if (clean.size() < 2 || clean.size() > 6) {
            throw new IllegalArgumentException("A poll needs 2 to 6 different options");
        }
        return clean;
    }

    static String cleanKind(String kind) {
        String k = kind == null ? "" : kind.strip().toUpperCase(Locale.ROOT);
        if (!KINDS.contains(k)) {
            throw new IllegalArgumentException("Type must be POST, POLL, NOTICE or EVENT");
        }
        return k;
    }

    static String cleanAction(String action) {
        String a = action == null ? "" : action.strip().toUpperCase(Locale.ROOT);
        if (!a.equals("APPROVE") && !a.equals("HIDE")) {
            throw new IllegalArgumentException("Action must be APPROVE or HIDE");
        }
        return a;
    }

    private static boolean isAdmin(CurrentSociety society) {
        return society.hasRole(SocietyRole.SOCIETY_ADMIN);
    }

    private static String join(String... parts) {
        StringBuilder b = new StringBuilder();
        for (String p : parts) {
            if (p != null && !p.isBlank()) {
                b.append(b.length() == 0 ? "" : "\n").append(p);
            }
        }
        return b.toString();
    }

    private static String title(PostRow p) {
        return p.title() != null ? p.title() : p.body();
    }

    private static String kindWord(PostRow p) {
        return switch (p.kind()) {
            case "POLL" -> "Poll";
            case "NOTICE" -> "Notice";
            case "EVENT" -> "Event";
            default -> "Post";
        };
    }

    static ResponseStatusException postNotFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Post not found");
    }

    static ResponseStatusException commentNotFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Comment not found");
    }
}
