package com.jannetai.backend.society.web;

import com.jannetai.backend.society.helpdesk.HelpdeskService;
import com.jannetai.backend.society.helpdesk.dto.ComplaintDetail;
import com.jannetai.backend.society.helpdesk.dto.ComplaintSummary;
import com.jannetai.backend.society.helpdesk.dto.HelpdeskCategoryResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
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

    public HelpdeskController(HelpdeskService helpdeskService) {
        this.helpdeskService = helpdeskService;
    }

    @GetMapping("/categories")
    public List<HelpdeskCategoryResponse> categories() {
        return helpdeskService.categories();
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

    @GetMapping("/complaints/{complaintId}")
    public ComplaintDetail detail(@PathVariable String complaintId) {
        return helpdeskService.detail(complaintId);
    }

    @PostMapping("/complaints/{complaintId}/cancel")
    public ComplaintDetail cancel(@PathVariable String complaintId) {
        return helpdeskService.cancel(complaintId);
    }
}
