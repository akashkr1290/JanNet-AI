package com.jannetai.backend.society.web;

import com.jannetai.backend.society.gate.GateReportService;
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

    public SocietyReportDownloadController(GateReportService reportService) {
        this.reportService = reportService;
    }

    @Operation(summary = "The gate register of a link, as a page with a Download button")
    @GetMapping(GateReportService.PUBLIC_PATH + "{token}")
    public ResponseEntity<String> open(@PathVariable String token) {
        return ResponseEntity.ok()
                .contentType(HTML)
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .header("Content-Security-Policy", PAGE_POLICY)
                .header("Referrer-Policy", "no-referrer")
                .body(reportService.openPage(token));
    }

    @Operation(summary = "The gate register PDF of a link")
    @GetMapping(value = GateReportService.PUBLIC_PATH + "{token}/pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    public ResponseEntity<byte[]> pdf(@PathVariable String token) {
        return GateController.pdf(reportService.openPdf(token));
    }
}
