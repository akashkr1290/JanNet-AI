package com.jannetai.backend.society.web;

import com.jannetai.backend.society.gate.dto.ReportLinkResponse;
import com.jannetai.backend.society.guard.GuardDeskService;
import com.jannetai.backend.society.guard.RoundService;
import com.jannetai.backend.society.guard.dto.GuardDtos.CloseReportRequest;
import com.jannetai.backend.society.guard.dto.GuardDtos.HandoverRequest;
import com.jannetai.backend.society.guard.dto.GuardDtos.HandoverResponse;
import com.jannetai.backend.society.guard.dto.GuardDtos.KnownVisitor;
import com.jannetai.backend.society.guard.dto.GuardDtos.PointRequest;
import com.jannetai.backend.society.guard.dto.GuardDtos.PointResponse;
import com.jannetai.backend.society.guard.dto.GuardDtos.ReportResponse;
import com.jannetai.backend.society.guard.dto.GuardDtos.RoundResponse;
import com.jannetai.backend.society.guard.dto.GuardDtos.ScanRequest;
import com.jannetai.backend.society.guard.dto.GuardDtos.SearchResponse;
import com.jannetai.backend.society.guard.dto.GuardDtos.ShiftResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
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

import java.util.List;

/** Inside the current society, for guards and the Society Admin: search, shift, reports and rounds. */
@RestController
@RequestMapping("/api/v1/society/guard")
@Tag(name = "Society guard", description = "Known visitors, search, handover, reports and rounds")
public class GuardController {

    private final GuardDeskService desk;
    private final RoundService rounds;

    public GuardController(GuardDeskService desk, RoundService rounds) {
        this.desk = desk;
        this.rounds = rounds;
    }

    @Operation(summary = "Who came with this mobile number before (last 90 days)")
    @GetMapping("/known")
    public KnownVisitor known(@RequestParam String phone) {
        return desk.known(phone);
    }

    @Operation(summary = "Search by flat, name, company, mobile or vehicle number (last 30 days)")
    @GetMapping("/search")
    public SearchResponse search(@RequestParam String text) {
        return desk.search(text);
    }

    @Operation(summary = "Numbers of today and the note of the guard before")
    @GetMapping("/shift")
    public ShiftResponse shift() {
        return desk.shift();
    }

    @Operation(summary = "Hand over the gate; the guard's own duty ends")
    @PostMapping("/handovers")
    @ResponseStatus(HttpStatus.CREATED)
    public HandoverResponse handOver(@RequestBody HandoverRequest request) {
        return desk.handOver(request.note());
    }

    @GetMapping("/handovers")
    public List<HandoverResponse> handovers() {
        return desk.handovers();
    }

    @PostMapping("/handovers/{handoverId}/seen")
    public ShiftResponse seen(@PathVariable String handoverId) {
        return desk.seen(handoverId);
    }

    @Operation(summary = "Report something to the Society Admin, with one optional photo")
    @PostMapping(value = "/reports", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public ReportResponse report(@RequestParam(value = "place", required = false) String place,
                                 @RequestParam("words") String words,
                                 @RequestPart(value = "photo", required = false) MultipartFile photo) {
        return desk.report(place, words, photo);
    }

    @GetMapping("/reports")
    public List<ReportResponse> reports() {
        return desk.reports();
    }

    @Operation(summary = "Society Admin: the report is dealt with")
    @PostMapping("/reports/{reportId}/close")
    public ReportResponse closeReport(@PathVariable String reportId, @RequestBody CloseReportRequest request) {
        return desk.closeReport(reportId, request.note());
    }

    @GetMapping("/round-points")
    public List<PointResponse> points() {
        return rounds.points();
    }

    @Operation(summary = "Society Admin adds a place for rounds")
    @PostMapping("/round-points")
    @ResponseStatus(HttpStatus.CREATED)
    public List<PointResponse> addPoint(@RequestBody PointRequest request) {
        return rounds.addPoint(request.name());
    }

    @DeleteMapping("/round-points/{pointId}")
    public List<PointResponse> removePoint(@PathVariable String pointId) {
        return rounds.removePoint(pointId);
    }

    @Operation(summary = "Society Admin: a link (15 minutes) to the QR codes to print")
    @PostMapping("/round-points/sheet-link")
    public ReportLinkResponse sheetLink() {
        return rounds.sheetLink();
    }

    @Operation(summary = "My round now, or the points of a new one")
    @GetMapping("/rounds/current")
    public RoundResponse currentRound() {
        return rounds.current();
    }

    @Operation(summary = "A scanned point; the first starts a round and the last ends it")
    @PostMapping("/rounds/scan")
    public RoundResponse scan(@RequestBody ScanRequest request) {
        return rounds.scan(request.code());
    }

    @PostMapping("/rounds/end")
    public RoundResponse endRound() {
        return rounds.end();
    }

    @GetMapping("/rounds")
    public List<RoundResponse> roundHistory() {
        return rounds.history();
    }
}
