package com.jannetai.backend.society.web;

import com.jannetai.backend.society.gate.GateReportService;
import com.jannetai.backend.society.gate.VisitorCodePage;
import com.jannetai.backend.society.guard.RoundService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;

/**
 * Opens a gate register link made by POST
 * /api/v1/society/gate/register/pdf-link. No login: like a presigned file
 * link, holding the random link is the permission, for 15 minutes (see
 * GateReportLinks). The link opens a page; the PDF is behind its button.
 */
@RestController
@Tag(name = "Society gate", description = "JanNet Society: visitors, approvals and the gate register")
public class SocietyReportDownloadController {

    /** The page has one inline style block, no scripts and loads nothing. */
    private static final String PAGE_POLICY = "default-src 'none'; style-src 'unsafe-inline'; base-uri 'none'; "
            + "form-action 'none'; frame-ancestors 'none'";
    private static final MediaType HTML = new MediaType("text", "html", StandardCharsets.UTF_8);

    private final GateReportService reportService;
    private final VisitorCodePage visitorCodes;
    private final RoundService rounds;

    public SocietyReportDownloadController(GateReportService reportService, VisitorCodePage visitorCodes,
                                           RoundService rounds) {
        this.reportService = reportService;
        this.visitorCodes = visitorCodes;
        this.rounds = rounds;
    }

    @Operation(summary = "The gate register of a link, as a page with a Download button")
    @GetMapping(GateReportService.PUBLIC_PATH + "{token}")
    public ResponseEntity<String> open(@PathVariable String token) {
        return page(reportService.openPage(token));
    }

    @Operation(summary = "A guest's entry code as a QR code")
    @GetMapping(VisitorCodePage.PUBLIC_PATH + "{societyId}/{passId}")
    public ResponseEntity<String> visitorCode(@PathVariable String societyId, @PathVariable String passId) {
        return page(visitorCodes.open(societyId, passId));
    }

    @Operation(summary = "The QR codes of the round points, to print")
    @GetMapping(RoundService.PUBLIC_PATH + "{token}")
    public ResponseEntity<String> roundPoints(@PathVariable String token) {
        return page(rounds.openSheet(token));
    }

    private static ResponseEntity<String> page(String html) {
        return ResponseEntity.ok()
                .contentType(HTML)
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .header("Content-Security-Policy", PAGE_POLICY)
                .header("Referrer-Policy", "no-referrer")
                .body(html);
    }

    @Operation(summary = "The gate register PDF of a link")
    @GetMapping(value = GateReportService.PUBLIC_PATH + "{token}/pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    public ResponseEntity<byte[]> pdf(@PathVariable String token) {
        return GateController.pdf(reportService.openPdf(token));
    }
}
