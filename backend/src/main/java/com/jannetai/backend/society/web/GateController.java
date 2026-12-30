package com.jannetai.backend.society.web;

import com.jannetai.backend.society.gate.GateReportService;
import com.jannetai.backend.society.gate.GateService;
import com.jannetai.backend.society.gate.dto.FlatContact;
import com.jannetai.backend.society.gate.dto.GateDeskResponse;
import com.jannetai.backend.society.gate.dto.GateEntryResponse;
import com.jannetai.backend.society.gate.dto.GuardDecisionRequest;
import com.jannetai.backend.society.gate.dto.ReportLinkResponse;
import com.jannetai.backend.society.gate.dto.ResidentDecisionRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDate;
import java.util.List;

/**
 * Inside the current society (society token): the gate register. Guards log
 * visitors and mark exits; residents answer for their own flats.
 */
@RestController
@RequestMapping("/api/v1/society/gate")
@Tag(name = "Society gate", description = "JanNet Society: visitors, approvals and the gate register")
public class GateController {

    private final GateService gateService;
    private final GateReportService reportService;

    public GateController(GateService gateService, GateReportService reportService) {
        this.gateService = gateService;
        this.reportService = reportService;
    }

    @Operation(summary = "Guard desk: waiting, inside, parcels and today's latest entries")
    @GetMapping("/desk")
    public GateDeskResponse desk() {
        return gateService.desk();
    }

    @Operation(summary = "Guard logs a visitor for a flat and asks the residents (optional photo)")
    @PostMapping(value = "/entries", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public GateEntryResponse logVisitor(@RequestParam("kind") String kind,
                                        @RequestParam("visitorName") String visitorName,
                                        @RequestParam(value = "visitorPhone", required = false) String visitorPhone,
                                        @RequestParam(value = "guestCount", required = false) Integer guestCount,
                                        @RequestParam(value = "vehiclePlate", required = false) String vehiclePlate,
                                        @RequestParam(value = "vehicleType", required = false) String vehicleType,
                                        @RequestParam(value = "company", required = false) String company,
                                        @RequestParam("unitId") String unitId,
                                        @RequestPart(value = "photo", required = false) MultipartFile photo) {
        return gateService.logVisitor(kind, visitorName, visitorPhone, guestCount, vehiclePlate, vehicleType, company,
                unitId, photo);
    }

    @Operation(summary = "Same for one delivery or service person who goes to up to 5 flats (repeat unitId)")
    @PostMapping(value = "/visits", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public List<GateEntryResponse> logVisitors(@RequestParam("kind") String kind,
                                               @RequestParam("visitorName") String visitorName,
                                               @RequestParam(value = "visitorPhone", required = false) String visitorPhone,
                                               @RequestParam(value = "guestCount", required = false) Integer guestCount,
                                               @RequestParam(value = "vehiclePlate", required = false) String vehiclePlate,
                                               @RequestParam(value = "vehicleType", required = false) String vehicleType,
                                               @RequestParam(value = "company", required = false) String company,
                                               @RequestParam("unitId") List<String> unitIds,
                                               @RequestPart(value = "photo", required = false) MultipartFile photo) {
        return gateService.logVisitors(kind, visitorName, visitorPhone, guestCount, vehiclePlate, vehicleType, company,
                unitIds, photo);
    }

    @GetMapping("/entries/{entryId}")
    public GateEntryResponse detail(@PathVariable String entryId) {
        return gateService.detail(entryId);
    }

    @Operation(summary = "Resident answers for their flat: APPROVE, DENY or LEAVE_AT_GATE (deliveries)")
    @PostMapping("/entries/{entryId}/decision")
    public GateEntryResponse residentDecision(@PathVariable String entryId,
                                              @Valid @RequestBody ResidentDecisionRequest request) {
        return gateService.residentDecision(entryId, request.decision());
    }

    @Operation(summary = "Guard decides after phoning the flat: LET_IN (with a note), TURN_AWAY or KEEP_PARCEL")
    @PostMapping("/entries/{entryId}/guard-decision")
    public GateEntryResponse guardDecision(@PathVariable String entryId,
                                           @Valid @RequestBody GuardDecisionRequest request) {
        return gateService.guardDecision(entryId, request.decision(), request.note());
    }

    @Operation(summary = "Mobile numbers of the flat's residents while a visitor waits (guard desk)")
    @GetMapping("/entries/{entryId}/contacts")
    public List<FlatContact> contacts(@PathVariable String entryId) {
        return gateService.contacts(entryId);
    }

    @PostMapping("/entries/{entryId}/exit")
    public GateEntryResponse markExit(@PathVariable String entryId) {
        return gateService.markExit(entryId);
    }

    @PostMapping("/entries/{entryId}/collected")
    public GateEntryResponse markCollected(@PathVariable String entryId) {
        return gateService.markCollected(entryId);
    }

    @Operation(summary = "The register of one day (Indian date, default today), oldest first (guard desk)")
    @GetMapping("/register")
    public List<GateEntryResponse> register(
            @RequestParam(value = "date", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return gateService.register(date);
    }

    @Operation(summary = "The register of one day as a PDF (guard desk)")
    @GetMapping(value = "/register.pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    public ResponseEntity<byte[]> registerPdf(
            @RequestParam(value = "date", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return pdf(reportService.download(date));
    }

    @Operation(summary = "A link (15 minutes) to the register page with its PDF download, for the app to open in a browser")
    @PostMapping("/register/pdf-link")
    public ReportLinkResponse registerPdfLink(
            @RequestParam(value = "date", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return reportService.link(date);
    }

    static ResponseEntity<byte[]> pdf(GateReportService.Report report) {
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(report.fileName()).build().toString())
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(report.bytes());
    }

    @Operation(summary = "Resident: visitors waiting at the gate for my flats")
    @GetMapping("/waiting")
    public List<GateEntryResponse> waitingForMe() {
        return gateService.waitingForMe();
    }

    @Operation(summary = "Resident: everyone who came to my flats in the last days (1 to 30, default 7)")
    @GetMapping("/my-visitors")
    public List<GateEntryResponse> myVisitors(@RequestParam(value = "days", required = false) Integer days) {
        return gateService.myVisitors(days);
    }
}
