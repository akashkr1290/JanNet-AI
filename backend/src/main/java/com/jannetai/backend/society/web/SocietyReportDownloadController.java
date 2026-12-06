package com.jannetai.backend.society.web;

import com.jannetai.backend.society.gate.GateReportService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/**
 * Opens a one-time gate register link made by POST
 * /api/v1/society/gate/register/pdf-link. No login: like a presigned file
 * link, holding the random link is the permission, and it works once for
 * 5 minutes (see GateReportLinks).
 */
@RestController
@Tag(name = "Society gate", description = "JanNet Society: visitors, approvals and the gate register")
public class SocietyReportDownloadController {

    private final GateReportService reportService;

    public SocietyReportDownloadController(GateReportService reportService) {
        this.reportService = reportService;
    }

    @Operation(summary = "Download the gate register PDF with a one-time link")
    @GetMapping(value = GateReportService.PUBLIC_PATH + "{token}", produces = MediaType.APPLICATION_PDF_VALUE)
    public ResponseEntity<byte[]> open(@PathVariable String token) {
        return GateController.pdf(reportService.open(token));
    }
}
