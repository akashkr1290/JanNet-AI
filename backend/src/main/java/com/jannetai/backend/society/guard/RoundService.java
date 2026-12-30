package com.jannetai.backend.society.guard;

import com.jannetai.backend.society.SocietyContext.CurrentSociety;
import com.jannetai.backend.society.SocietyJdbc;
import com.jannetai.backend.society.audit.SocietyAudit;
import com.jannetai.backend.society.gate.GateAccess;
import com.jannetai.backend.society.gate.GateReportLinks;
import com.jannetai.backend.society.gate.GateRules;
import com.jannetai.backend.society.gate.QrCode;
import com.jannetai.backend.society.gate.dto.ReportLinkResponse;
import com.jannetai.backend.society.guard.GuardStore.PointRow;
import com.jannetai.backend.society.guard.GuardStore.RoundRow;
import com.jannetai.backend.society.guard.GuardStore.ScanRow;
import com.jannetai.backend.society.guard.dto.GuardDtos.PointResponse;
import com.jannetai.backend.society.guard.dto.GuardDtos.RoundPoint;
import com.jannetai.backend.society.guard.dto.GuardDtos.RoundResponse;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.util.HtmlUtils;

import java.security.SecureRandom;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Rounds: the Society Admin names the points (back gate, pump room) and prints
 * a QR code for each; a guard scans them one after the other. The first scan
 * starts a round, the last point ends it. A round left open ends after 3 hours.
 *
 * <p>It shows that a phone read the printed code at that time. A photo of the
 * code would work too, so it does not prove by itself that the guard was there.
 */
@Service
public class RoundService {

    public static final String PUBLIC_PATH = "/api/v1/public/society-rounds/";
    static final String QR_PREFIX = "MYNIVJAN-P:";
    static final int MAX_POINTS = 40;
    static final int OPEN_HOURS = 3;
    private static final String LETTERS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final SocietyJdbc societyJdbc;
    private final GuardStore store;
    private final GateAccess access;
    private final SocietyAudit audit;
    /** Links to the page to print; its own list, apart from the gate register's. */
    private final GateReportLinks links = new GateReportLinks();

    public RoundService(SocietyJdbc societyJdbc, GuardStore store, GateAccess access, SocietyAudit audit) {
        this.societyJdbc = societyJdbc;
        this.store = store;
        this.access = access;
        this.audit = audit;
    }

    // ----- points (Society Admin) -----

    public List<PointResponse> points() {
        access.requireDesk();
        return pointList(societyJdbc.current());
    }

    public List<PointResponse> addPoint(String name) {
        access.requireAdmin();
        NamedParameterJdbcTemplate db = societyJdbc.current();
        String clean = GateRules.optional(name, 60, "Name");
        if (clean == null || clean.length() < 2) {
            throw new IllegalArgumentException("Write the name of the place");
        }
        List<PointRow> now = store.points(db);
        if (now.size() >= MAX_POINTS) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "At most " + MAX_POINTS + " points");
        }
        if (now.stream().anyMatch(p -> p.name().equalsIgnoreCase(clean))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This place is already on the list");
        }
        StringBuilder token = new StringBuilder();
        for (int i = 0; i < 16; i++) {
            token.append(LETTERS.charAt(RANDOM.nextInt(LETTERS.length())));
        }
        String id = UUID.randomUUID().toString();
        store.insertPoint(db, new PointRow(0, id, clean, token.toString()));
        audit.record("ROUND_POINT_ADDED", "ROUND_POINT", id, clean);
        return pointList(db);
    }

    public List<PointResponse> removePoint(String pointId) {
        access.requireAdmin();
        NamedParameterJdbcTemplate db = societyJdbc.current();
        if (!store.removePoint(db, pointId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Point not found");
        }
        audit.record("ROUND_POINT_REMOVED", "ROUND_POINT", pointId, null);
        return pointList(db);
    }

    /** A link (15 minutes) to a page with every QR code, to print. */
    public ReportLinkResponse sheetLink() {
        CurrentSociety society = access.requireAdmin();
        if (store.points(societyJdbc.current()).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Add a point first");
        }
        Instant now = Instant.now();
        String token = links.issue(society.dbName(), society.name(), "rounds",
                GateRules.indianDate(LocalDateTime.now()), now);
        return new ReportLinkResponse(PUBLIC_PATH + token, "round-points.html", now.plusSeconds(15 * 60));
    }

    public String openSheet(String token) {
        GateReportLinks.Ticket ticket = links.find(token, Instant.now())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "This link has expired. Open the page again from the app."));
        return sheet(ticket.societyName(), store.points(societyJdbc.forDatabase(ticket.dbName())));
    }

    static String sheet(String societyName, List<PointRow> points) {
        String cards = points.stream().map(p -> "<section>" + QrCode.svg(QR_PREFIX + p.token(), "QR code")
                + "<h2>" + HtmlUtils.htmlEscape(p.name()) + "</h2><p>" + HtmlUtils.htmlEscape(societyName)
                + "</p></section>").collect(Collectors.joining("\n"));
        return """
                <!doctype html>
                <html lang="en">
                <head>
                <meta charset="utf-8">
                <meta name="viewport" content="width=device-width, initial-scale=1">
                <meta name="robots" content="noindex, nofollow">
                <title>Round points, %1$s</title>
                <style>*{box-sizing:border-box}body{margin:0;padding:16px;background:#fff;color:#000;font:16px/1.4 Roboto,system-ui,sans-serif}
                main{display:grid;grid-template-columns:repeat(auto-fill,minmax(240px,1fr));gap:16px}section{border:1px dashed #888;padding:14px;text-align:center;break-inside:avoid}
                svg{width:100%%;max-width:240px;height:auto}h2{font-size:21px;margin:6px 0 0}p{margin:2px 0}@media print{.note{display:none}}</style>
                </head>
                <body><p class="note">Print this page with the menu of the browser, cut out the codes and fix each one at its place.</p>
                <main>
                %2$s
                </main></body>
                </html>
                """.formatted(HtmlUtils.htmlEscape(societyName), cards);
    }

    // ----- rounds (guard) -----

    /** The round I am on, or the points a new one has. */
    public RoundResponse current() {
        CurrentSociety society = access.requireDesk();
        NamedParameterJdbcTemplate db = societyJdbc.current();
        return open(db, society).map(r -> withAllPoints(db, r)).orElseGet(() -> fresh(db));
    }

    public RoundResponse scan(String code) {
        CurrentSociety society = access.requireDesk();
        String clean = code == null ? "" : code.strip();
        if (!clean.startsWith(QR_PREFIX)) {
            throw new IllegalArgumentException("This is not a round point of MyNivjan");
        }
        NamedParameterJdbcTemplate db = societyJdbc.current();
        String token = clean.substring(QR_PREFIX.length());
        List<PointRow> points = store.points(db);
        PointRow point = points.stream().filter(p -> p.token().equals(token)).findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "This point is not on the list any more. Tell the Society Admin."));
        LocalDateTime now = LocalDateTime.now();
        RoundRow round = open(db, society).orElseGet(() -> {
            store.insertRound(db, new RoundRow(0, UUID.randomUUID().toString(), society.userId(),
                    access.personName(society.userId()), now, null, points.size()));
            return open(db, society).orElseThrow();
        });
        if (!store.insertScan(db, new ScanRow(round.id(), point.id(), point.name(), now))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, point.name() + " is already done on this round");
        }
        RoundResponse result = withAllPoints(db, round);
        if (result.points().stream().allMatch(p -> p.scannedAt() != null)) {
            store.endRound(db, round.id(), now);
            return new RoundResponse(result.roundId(), result.guardName(), result.startedAt(), now, result.done(),
                    result.total(), result.points());
        }
        return result;
    }

    /** The guard stops before the last point. */
    public RoundResponse end() {
        CurrentSociety society = access.requireDesk();
        NamedParameterJdbcTemplate db = societyJdbc.current();
        open(db, society).ifPresent(r -> store.endRound(db, r.id(), LocalDateTime.now()));
        return fresh(db);
    }

    /** The last 60 rounds with the points that were passed. */
    public List<RoundResponse> history() {
        access.requireDesk();
        NamedParameterJdbcTemplate db = societyJdbc.current();
        List<RoundRow> rounds = store.rounds(db, 60);
        Map<Long, List<ScanRow>> scans = store.scans(db, rounds.stream().map(RoundRow::id).toList()).stream()
                .collect(Collectors.groupingBy(ScanRow::roundId));
        return rounds.stream().map(r -> {
            List<RoundPoint> done = scans.getOrDefault(r.id(), List.of()).stream()
                    .map(s -> new RoundPoint(s.pointName(), s.scannedAt())).toList();
            return new RoundResponse(r.publicId(), r.guardName(), r.startedAt(), r.endedAt(), done.size(),
                    Math.max(r.total(), done.size()), done);
        }).toList();
    }

    // ----- helpers -----

    private Optional<RoundRow> open(NamedParameterJdbcTemplate db, CurrentSociety society) {
        return store.openRound(db, society.userId(), LocalDateTime.now().minusHours(OPEN_HOURS));
    }

    private RoundResponse fresh(NamedParameterJdbcTemplate db) {
        List<RoundPoint> points = store.points(db).stream().map(p -> new RoundPoint(p.name(), null)).toList();
        return new RoundResponse(null, null, null, null, 0, points.size(), points);
    }

    private RoundResponse withAllPoints(NamedParameterJdbcTemplate db, RoundRow r) {
        Map<Long, LocalDateTime> done = store.scans(db, List.of(r.id())).stream()
                .collect(Collectors.toMap(ScanRow::pointId, ScanRow::scannedAt));
        List<RoundPoint> points = store.points(db).stream().map(p -> new RoundPoint(p.name(), done.get(p.id()))).toList();
        int passed = (int) points.stream().filter(p -> p.scannedAt() != null).count();
        return new RoundResponse(r.publicId(), r.guardName(), r.startedAt(), r.endedAt(), passed, points.size(), points);
    }

    private List<PointResponse> pointList(NamedParameterJdbcTemplate db) {
        return store.points(db).stream().map(p -> new PointResponse(p.publicId(), p.name())).toList();
    }
}
