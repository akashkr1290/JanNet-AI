package com.jannetai.backend.society.web;

import com.jannetai.backend.society.audit.SocietyAuditService;
import com.jannetai.backend.society.audit.SocietyAuditService.AuditEntryResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Inside the current society: the Society Admin reads the audit log. */
@RestController
@RequestMapping("/api/v1/society/audit")
@Tag(name = "Society audit log", description = "JanNet Society: who did what (Society Admin only)")
public class SocietyAuditController {

    private final SocietyAuditService auditService;

    public SocietyAuditController(SocietyAuditService auditService) {
        this.auditService = auditService;
    }

    @Operation(summary = "Newest first, 50 a page; pass the last auditId as before= for the next page")
    @GetMapping
    public List<AuditEntryResponse> list(@RequestParam(required = false) Long before) {
        return auditService.list(before);
    }
}
