package com.jannetai.backend.society.gate;

import com.jannetai.backend.society.SocietyContext.CurrentSociety;
import com.jannetai.backend.society.SocietyJdbc;
import com.jannetai.backend.society.gate.dto.ReportLinkResponse;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * The daily gate register for guards and the Society Admin: a direct PDF
 * download with the society token, or a short-lived link the app opens in the
 * browser (a page, with the PDF behind its Download button).
 */
@Service
public class GateReportService {

    public static final String PUBLIC_PATH = "/api/v1/public/society-reports/";

    private final SocietyJdbc societyJdbc;
    private final GateStore store;
    private final GateAccess access;
    private final GateReportPdf pdf;
    private final GateReportPage page;
    private final GateReportLinks links;

    public GateReportService(SocietyJdbc societyJdbc, GateStore store, GateAccess access, GateReportPdf pdf,
                             GateReportPage page, GateReportLinks links) {
        this.societyJdbc = societyJdbc;
        this.store = store;
        this.access = access;
        this.pdf = pdf;
        this.page = page;
        this.links = links;
    }

    /** A PDF with its file name. */
    public record Report(String fileName, byte[] bytes) {
    }

    /** The PDF of one day (default today), for the guard desk. */
    public Report download(LocalDate day) {
        CurrentSociety society = access.requireDesk();
        LocalDate wanted = dayOrToday(day);
        return render(society.dbName(), society.name(), slug(society.dbName()), wanted);
    }

    /** A short-lived link to the register of one day (default today), for the guard desk. */
    public ReportLinkResponse link(LocalDate day) {
        CurrentSociety society = access.requireDesk();
        LocalDate wanted = dayOrToday(day);
        Instant now = Instant.now();
        String token = links.issue(society.dbName(), society.name(), slug(society.dbName()), wanted, now);
        return new ReportLinkResponse(PUBLIC_PATH + token, fileName(slug(society.dbName()), wanted),
                now.plus(GateReportLinks.TTL));
    }

    /** The register page of a link (no login: holding the link is the permission). */
    public String openPage(String token) {
        GateReportLinks.Ticket ticket = ticket(token);
        return page.build(ticket.societyName(), ticket.day(), entries(ticket.dbName(), ticket.day()), token + "/pdf");
    }

    /** The PDF of a link, from the page's Download button. */
    public Report openPdf(String token) {
        GateReportLinks.Ticket ticket = ticket(token);
        return render(ticket.dbName(), ticket.societyName(), ticket.societySlug(), ticket.day());
    }

    private GateReportLinks.Ticket ticket(String token) {
        return links.find(token, Instant.now())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "This link has expired. Open the register again from the app."));
    }

    Report render(String dbName, String societyName, String slug, LocalDate day) {
        return new Report(fileName(slug, day),
                pdf.build(societyName, day, entries(dbName, day), LocalDateTime.now()));
    }

    private List<GateStore.EntryRow> entries(String dbName, LocalDate day) {
        LocalDateTime[] range = GateRules.dayInUtc(day);
        return store.entriesBetween(societyJdbc.forDatabase(dbName), range[0], range[1], GateService.REGISTER_LIMIT);
    }

    static LocalDate dayOrToday(LocalDate day) {
        LocalDate today = GateRules.indianDate(LocalDateTime.now());
        if (day == null) {
            return today;
        }
        if (day.isAfter(today)) {
            throw new IllegalArgumentException("Pick today or an earlier day");
        }
        return day;
    }

    static String slug(String dbName) {
        return dbName.startsWith("jn_soc_") ? dbName.substring("jn_soc_".length()) : dbName;
    }

    static String fileName(String slug, LocalDate day) {
        return "gate-register-" + slug.replace('_', '-') + "-" + day + ".pdf";
    }
}
