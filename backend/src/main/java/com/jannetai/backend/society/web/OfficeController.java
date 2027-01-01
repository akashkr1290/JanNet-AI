package com.jannetai.backend.society.web;

import com.jannetai.backend.society.office.DocumentService;
import com.jannetai.backend.society.office.MachineService;
import com.jannetai.backend.society.office.MeetingService;
import com.jannetai.backend.society.office.ReportService;
import com.jannetai.backend.society.office.dto.OfficeDtos.ComingRequest;
import com.jannetai.backend.society.office.dto.OfficeDtos.DocumentResponse;
import com.jannetai.backend.society.office.dto.OfficeDtos.LinkResponse;
import com.jannetai.backend.society.office.dto.OfficeDtos.MachineRequest;
import com.jannetai.backend.society.office.dto.OfficeDtos.MachinesResponse;
import com.jannetai.backend.society.office.dto.OfficeDtos.MeetingRequest;
import com.jannetai.backend.society.office.dto.OfficeDtos.MeetingResponse;
import com.jannetai.backend.society.office.dto.OfficeDtos.MinutesRequest;
import com.jannetai.backend.society.office.dto.OfficeDtos.MonthReport;
import com.jannetai.backend.society.office.dto.OfficeDtos.ServiceRequest;
import com.jannetai.backend.society.office.dto.OfficeDtos.StopRequest;
import com.jannetai.backend.society.office.dto.OfficeDtos.VoteRequest;
import com.jannetai.backend.society.office.dto.OfficeDtos.VotingRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/** The society office: machines and services, documents, meetings with voting, and the month report. */
@RestController
@RequestMapping("/api/v1/society")
@Tag(name = "Society office", description = "Machines, documents, meetings and reports")
public class OfficeController {

    private final MachineService machines;
    private final DocumentService documents;
    private final MeetingService meetings;
    private final ReportService reports;

    public OfficeController(MachineService machines, DocumentService documents, MeetingService meetings, ReportService reports) {
        this.machines = machines;
        this.documents = documents;
        this.meetings = meetings;
        this.reports = reports;
    }

    // ----- machines: read by the admin team, changed by the Society Admin -----

    @GetMapping("/machines")
    public MachinesResponse machines() {
        return machines.list();
    }

    @PostMapping("/machines")
    @ResponseStatus(HttpStatus.CREATED)
    public MachinesResponse addMachine(@RequestBody MachineRequest request) {
        return machines.add(request);
    }

    @PutMapping("/machines/{machineId}")
    public MachinesResponse changeMachine(@PathVariable String machineId, @RequestBody MachineRequest request) {
        return machines.change(machineId, request);
    }

    @DeleteMapping("/machines/{machineId}")
    public MachinesResponse removeMachine(@PathVariable String machineId) {
        return machines.remove(machineId);
    }

    @Operation(summary = "A service was done; sets the next day and can add the cost to the expenses")
    @PostMapping("/machines/{machineId}/service")
    public MachinesResponse serviced(@PathVariable String machineId, @RequestBody ServiceRequest request) {
        return machines.service(machineId, request);
    }

    @Operation(summary = "It stopped or works again; the block and the maintenance team are told")
    @PostMapping("/machines/{machineId}/stop")
    public MachinesResponse stop(@PathVariable String machineId, @RequestBody StopRequest request) {
        return machines.stop(machineId, request);
    }

    // ----- documents -----

    @GetMapping("/documents")
    public List<DocumentResponse> documents() {
        return documents.list();
    }

    @Operation(summary = "Society Admin: add a PDF or photo for residents or only for the admin team")
    @PostMapping(value = "/documents", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public List<DocumentResponse> addDocument(@RequestParam String title,
                                              @RequestParam(defaultValue = "false") boolean forCommittee,
                                              @RequestParam(defaultValue = "false") boolean tell,
                                              @RequestPart("file") MultipartFile file) {
        return documents.add(title, forCommittee, tell, file);
    }

    @PostMapping("/documents/{documentId}/open")
    public LinkResponse openDocument(@PathVariable String documentId) {
        return documents.open(documentId);
    }

    @DeleteMapping("/documents/{documentId}")
    public List<DocumentResponse> removeDocument(@PathVariable String documentId) {
        return documents.remove(documentId);
    }

    // ----- meetings -----

    @GetMapping("/meetings")
    public List<MeetingResponse> meetings() {
        return meetings.list();
    }

    @PostMapping("/meetings")
    @ResponseStatus(HttpStatus.CREATED)
    public MeetingResponse addMeeting(@RequestBody MeetingRequest request) {
        return meetings.create(request);
    }

    @PutMapping("/meetings/{meetingId}")
    public MeetingResponse changeMeeting(@PathVariable String meetingId, @RequestBody MeetingRequest request) {
        return meetings.change(meetingId, request);
    }

    @PostMapping("/meetings/{meetingId}/cancel")
    public MeetingResponse cancelMeeting(@PathVariable String meetingId) {
        return meetings.cancel(meetingId);
    }

    @Operation(summary = "Society Admin: open the voting once, until a fixed time")
    @PostMapping("/meetings/{meetingId}/voting")
    public MeetingResponse openVoting(@PathVariable String meetingId, @RequestBody VotingRequest request) {
        return meetings.openVoting(meetingId, request.until());
    }

    @Operation(summary = "Owner or co-owner: the vote of a flat, changeable while the voting is open")
    @PostMapping("/meetings/{meetingId}/items/{itemId}/vote")
    public MeetingResponse vote(@PathVariable String meetingId, @PathVariable long itemId, @RequestBody VoteRequest request) {
        return meetings.vote(meetingId, itemId, request.unitId(), request.choice());
    }

    @PostMapping("/meetings/{meetingId}/coming")
    public MeetingResponse coming(@PathVariable String meetingId, @RequestBody ComingRequest request) {
        return meetings.coming(meetingId, request.unitId(), request.coming());
    }

    @PutMapping("/meetings/{meetingId}/minutes")
    public MeetingResponse minutes(@PathVariable String meetingId, @RequestBody MinutesRequest request) {
        return meetings.minutes(meetingId, request.minutes());
    }

    // ----- reports -----

    @Operation(summary = "Admin team: money, repairs and gate of a month")
    @GetMapping("/reports")
    public MonthReport report(@RequestParam(required = false) String period) {
        return reports.month(period);
    }

    @Operation(summary = "Link to a file: REPORT (PDF), BILLS, PAYMENTS, EXPENSES or ATTENDANCE (CSV)")
    @PostMapping("/reports/download")
    public LinkResponse downloadReport(@RequestParam String kind, @RequestParam(required = false) String period) {
        return reports.download(kind, period);
    }
}
