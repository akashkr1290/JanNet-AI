package com.jannetai.backend.society.gate;

import com.jannetai.backend.society.gate.GateStore.EntryRow;
import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

/**
 * The daily gate register as a web page, opened from the guard desk. Phone
 * browsers save a PDF at once instead of showing it, so the app opens this
 * page first and the PDF is only downloaded when the person presses the
 * button. Same rows and the same privacy rule as {@link GateReportPdf}:
 * visitors' mobile numbers are left out. No scripts and nothing loaded from
 * other sites.
 */
@Component
public class GateReportPage {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("hh:mm a", Locale.ENGLISH);
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("EEEE, dd MMMM yyyy", Locale.ENGLISH);

    /** @param pdfHref address of the PDF, relative to this page */
    public String build(String societyName, LocalDate day, List<EntryRow> entries, String pdfHref) {
        long inside = entries.stream().filter(e -> e.status() == GateStatus.INSIDE).count();
        long denied = entries.stream()
                .filter(e -> e.status() == GateStatus.DENIED || e.status() == GateStatus.NO_ANSWER).count();
        StringBuilder rows = new StringBuilder();
        for (EntryRow e : entries) {
            rows.append("<tr>");
            cell(rows, "No.", GateRules.number(e.id()));
            cell(rows, "In", time(e.enteredAt()));
            cell(rows, "Visitor", e.visitorName() + (e.guestCount() > 1 ? " (+" + (e.guestCount() - 1) + ")" : "")
                    + (e.company() == null ? "" : ", " + e.company()));
            cell(rows, "Type", GateReportPdf.kind(e.kind()));
            cell(rows, "Flat", e.unitLabel() == null ? "-" : e.unitLabel());
            cell(rows, "Vehicle", e.vehiclePlate() == null ? "-" : GateRules.displayPlate(e.vehiclePlate()));
            cell(rows, "Let in by", GateReportPdf.letInBy(e));
            cell(rows, "Out", time(e.exitedAt()));
            cell(rows, "Status", GateReportPdf.status(e.status()));
            rows.append("</tr>\n");
        }
        if (entries.isEmpty()) {
            rows.append("<tr><td class=\"none\" colspan=\"9\">No entries on this day.</td></tr>\n");
        }
        String society = HtmlUtils.htmlEscape(societyName);
        return """
                <!doctype html>
                <html lang="en">
                <head>
                <meta charset="utf-8">
                <meta name="viewport" content="width=device-width, initial-scale=1">
                <meta name="robots" content="noindex, nofollow">
                <meta name="referrer" content="no-referrer">
                <title>Gate register, %1$s</title>
                <style>%2$s</style>
                </head>
                <body>
                <main>
                <h1>%1$s, gate register</h1>
                <p>%3$s (Indian time)</p>
                <p>Entries %4$d, still inside %5$d, not let in %6$d</p>
                <p class="bar"><a href="%7$s" download>Download PDF</a></p>
                <table>
                <thead><tr><th>No.</th><th>In</th><th>Visitor</th><th>Type</th><th>Flat</th><th>Vehicle</th><th>Let in by</th><th>Out</th><th>Status</th></tr></thead>
                <tbody>
                %8$s</tbody>
                </table>
                <p class="note">Visitors' mobile numbers are not shown. This page stops working after %9$d minutes. Open it again from the app.</p>
                </main>
                </body>
                </html>
                """.formatted(society, CSS, day.format(DAY), entries.size(), inside, denied,
                HtmlUtils.htmlEscape(pdfHref), rows, GateReportLinks.TTL.toMinutes());
    }

    private static String time(LocalDateTime utc) {
        return utc == null ? "-" : GateReportPdf.indian(utc, TIME);
    }

    private static void cell(StringBuilder out, String label, String text) {
        out.append("<td data-label=\"").append(label).append("\">").append(HtmlUtils.htmlEscape(text)).append("</td>");
    }

    /** Light and dark follow the phone. On a narrow screen each row becomes a card, so nothing is cut off. */
    private static final String CSS = """
            :root{color-scheme:light dark;--bg:#EAF1FF;--card:#fff;--ink:#0B1B3F;--sub:#33466F;--line:#D6E1F5;--main:#0F4FD8;--on:#fff}
            @media(prefers-color-scheme:dark){:root{--bg:#0D1B20;--card:#15282E;--ink:#F2FBFA;--sub:#C3D9D8;--line:#2A434A;--main:#2FD6C4;--on:#04211F}}
            *{box-sizing:border-box}body{margin:0;background:var(--bg);color:var(--ink);font:16px/1.45 Roboto,system-ui,sans-serif}
            main{max-width:1100px;margin:0 auto;padding:20px 16px 40px}h1{font-size:24px;line-height:1.2;margin:0 0 8px}p{margin:4px 0;color:var(--sub)}
            .bar{position:sticky;top:0;padding:12px 0;background:var(--bg)}.bar a{display:block;padding:15px;border-radius:14px;background:var(--main);color:var(--on);text-align:center;font-weight:700;text-decoration:none}
            table{width:100%;border-collapse:collapse;background:var(--card);border-radius:14px;overflow:hidden}th,td{padding:10px 12px;text-align:left;border-bottom:1px solid var(--line);font-size:15px;vertical-align:top}th{font-size:14px}
            .note{font-size:14px;margin-top:16px}
            @media(min-width:721px){.bar a{display:inline-block;padding:14px 28px}}
            @media(max-width:720px){thead{display:none}table,tbody,tr,td{display:block}table{background:none}tr{background:var(--card);border-radius:14px;margin-bottom:12px;padding:6px 0}td{display:flex;gap:12px;border:0;padding:5px 14px}td::before{content:attr(data-label);flex:0 0 84px;color:var(--sub)}td.none::before{content:none}}
            """;
}
