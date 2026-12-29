package com.jannetai.backend.society.web;

import com.jannetai.backend.society.helpdesk.HelpdeskCategoryService;
import com.jannetai.backend.society.helpdesk.HelpdeskService;
import com.jannetai.backend.society.helpdesk.dto.ComplaintDetail;
import com.jannetai.backend.society.helpdesk.dto.ComplaintSummary;
import com.jannetai.backend.society.helpdesk.dto.AssignRequest;
import com.jannetai.backend.society.helpdesk.dto.CloseRequest;
import com.jannetai.backend.society.helpdesk.dto.HelpdeskCategoryResponse;
import com.jannetai.backend.society.helpdesk.dto.ReopenRequest;
import com.jannetai.backend.society.helpdesk.dto.SaveCategoryRequest;
import com.jannetai.backend.society.helpdesk.dto.SetCategoryRequest;
import com.jannetai.backend.society.helpdesk.dto.WorkerOption;
import com.jannetai.backend.society.helpdesk.dto.WorkerTradesRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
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

/**
 * Inside the current society (society token): helpdesk complaints.
 * Residents file and follow their own complaints; the maintenance team and
 * Society Admin run the queue; workers handle the jobs given to them.
 */
@RestController
@RequestMapping("/api/v1/society/helpdesk")
@Tag(name = "Society helpdesk", description = "JanNet Society: complaints inside the society")
public class HelpdeskController {

    private final HelpdeskService helpdeskService;
    private final HelpdeskCategoryService categoryService;

    public HelpdeskController(HelpdeskService helpdeskService, HelpdeskCategoryService categoryService) {
        this.helpdeskService = helpdeskService;
        this.categoryService = categoryService;
    }

    @GetMapping("/categories")
    public List<HelpdeskCategoryResponse> categories() {
        return helpdeskService.categories();
    }

    @Operation(summary = "Society Admin adds a category with its time limit in hours")
    @PostMapping("/categories")
    @ResponseStatus(HttpStatus.CREATED)
    public HelpdeskCategoryResponse addCategory(@Valid @RequestBody SaveCategoryRequest request) {
        return categoryService.add(request);
    }

    @Operation(summary = "Society Admin changes a category's name and time limit")
    @PutMapping("/categories/{code}")
    public HelpdeskCategoryResponse changeCategory(@PathVariable String code,
                                                   @Valid @RequestBody SaveCategoryRequest request) {
        return categoryService.change(code, request);
    }

    @Operation(summary = "Society Admin removes a category without open complaints")
    @DeleteMapping("/categories/{code}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeCategory(@PathVariable String code) {
        categoryService.remove(code);
    }

    @Operation(summary = "File a complaint for one of my flats (description in any language, up to 3 photos)")
    @PostMapping(value = "/complaints", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public ComplaintDetail file(@RequestParam("unitId") String unitId,
                                @RequestParam("locationType") String locationType,
                                @RequestParam("description") String description,
                                @RequestPart(value = "photos", required = false) List<MultipartFile> photos) {
        return helpdeskService.file(unitId, locationType, description, photos);
    }

    @Operation(summary = "My complaints: group ACTIVE (default), RESOLVED or CLOSED")
    @GetMapping("/complaints/mine")
    public List<ComplaintSummary> mine(@RequestParam(value = "group", required = false) String group) {
        return helpdeskService.mine(group);
    }

    @Operation(summary = "Owner or co-owner: repairs inside their flat, also those the tenant filed (to look at)")
    @GetMapping("/complaints/of-flat")
    public List<ComplaintSummary> ofFlat(@RequestParam String unitId) {
        return helpdeskService.ofFlat(unitId);
    }

    @GetMapping("/complaints/{complaintId}")
    public ComplaintDetail detail(@PathVariable String complaintId) {
        return helpdeskService.detail(complaintId);
    }

    @PostMapping("/complaints/{complaintId}/cancel")
    public ComplaintDetail cancel(@PathVariable String complaintId) {
        return helpdeskService.cancel(complaintId);
    }

    @Operation(summary = "The resident who filed it closes a fixed complaint (optional rating 1-5)")
    @PostMapping("/complaints/{complaintId}/close")
    public ComplaintDetail close(@PathVariable String complaintId,
                                 @Valid @RequestBody(required = false) CloseRequest request) {
        return helpdeskService.close(complaintId, request == null ? null : request.rating(),
                request == null ? null : request.comment());
    }

    @Operation(summary = "The resident who filed it says it is not fixed")
    @PostMapping("/complaints/{complaintId}/reopen")
    public ComplaintDetail reopen(@PathVariable String complaintId, @Valid @RequestBody ReopenRequest request) {
        return helpdeskService.reopen(complaintId, request.reason());
    }

    // ---- maintenance team and Society Admin ----

    @Operation(summary = "Queue: status ACTIVE (default), ALL or one status; escalated=true for past the time limit")
    @GetMapping("/queue")
    public List<ComplaintSummary> queue(@RequestParam(value = "status", required = false) String status,
                                        @RequestParam(value = "escalated", defaultValue = "false") boolean escalated) {
        return helpdeskService.queue(status, escalated);
    }

    @PostMapping("/complaints/{complaintId}/category")
    public ComplaintDetail setCategory(@PathVariable String complaintId, @Valid @RequestBody SetCategoryRequest request) {
        return helpdeskService.setCategory(complaintId, request.categoryCode());
    }

    @Operation(summary = "Workers for this complaint: its trade first, fewest open jobs first, one suggested")
    @GetMapping("/complaints/{complaintId}/workers")
    public List<WorkerOption> workersFor(@PathVariable String complaintId) {
        return helpdeskService.workersFor(complaintId);
    }

    @PostMapping("/complaints/{complaintId}/assign")
    public ComplaintDetail assign(@PathVariable String complaintId, @Valid @RequestBody AssignRequest request) {
        return helpdeskService.assign(complaintId, request.workerMembershipId());
    }

    @GetMapping("/workers")
    public List<WorkerOption> workers() {
        return helpdeskService.workers();
    }

    @Operation(summary = "Society Admin: categories this worker handles")
    @PutMapping("/workers/{membershipId}/trades")
    public WorkerOption setTrades(@PathVariable String membershipId, @Valid @RequestBody WorkerTradesRequest request) {
        return helpdeskService.setTrades(membershipId, request.categoryCodes());
    }

    // ---- workers ----

    @Operation(summary = "My jobs: group TODO (default) or DONE")
    @GetMapping("/jobs")
    public List<ComplaintSummary> jobs(@RequestParam(value = "group", required = false) String group) {
        return helpdeskService.jobs(group);
    }

    @PostMapping("/complaints/{complaintId}/start")
    public ComplaintDetail start(@PathVariable String complaintId) {
        return helpdeskService.start(complaintId);
    }

    @Operation(summary = "Mark as fixed: at least one after photo, optional note")
    @PostMapping(value = "/complaints/{complaintId}/resolve", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ComplaintDetail resolve(@PathVariable String complaintId,
                                   @RequestParam(value = "note", required = false) String note,
                                   @RequestPart(value = "photos", required = false) List<MultipartFile> photos) {
        return helpdeskService.resolve(complaintId, note, photos);
    }
}
