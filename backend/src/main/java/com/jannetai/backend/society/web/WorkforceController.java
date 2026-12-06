package com.jannetai.backend.society.web;

import com.jannetai.backend.society.workforce.DutyService;
import com.jannetai.backend.society.workforce.dto.WorkforceDtos.DutyStatusResponse;
import com.jannetai.backend.society.workforce.dto.WorkforceDtos.GeofenceRequest;
import com.jannetai.backend.society.workforce.dto.WorkforceDtos.GeofenceResponse;
import com.jannetai.backend.society.workforce.dto.WorkforceDtos.LocationAck;
import com.jannetai.backend.society.workforce.dto.WorkforceDtos.LocationRequest;
import com.jannetai.backend.society.workforce.dto.WorkforceDtos.StaffAtGateResponse;
import com.jannetai.backend.society.workforce.dto.WorkforceDtos.WorkersLiveResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Inside the current society: worker duty, the staff list at the gate, the live map and the society boundary. */
@RestController
@RequestMapping("/api/v1/society")
@Tag(name = "Society workers", description = "JanNet Society: duty and attendance, live map of workers on duty, society boundary")
public class WorkforceController {

    private final DutyService dutyService;

    public WorkforceController(DutyService dutyService) {
        this.dutyService = dutyService;
    }

    @Operation(summary = "Worker, maintenance team or guard: my duty today and this month")
    @GetMapping("/duty/me")
    public DutyStatusResponse myDuty() {
        return dutyService.me();
    }

    @Operation(summary = "Start duty (inside the society boundary when it is set)")
    @PostMapping("/duty/start")
    public DutyStatusResponse startDuty(@RequestBody(required = false) LocationRequest request) {
        return request == null ? dutyService.start(null, null, null)
                : dutyService.start(request.latitude(), request.longitude(), request.accuracyM());
    }

    @Operation(summary = "End duty (location sharing stops and today's points are deleted)")
    @PostMapping("/duty/end")
    public DutyStatusResponse endDuty() {
        return dutyService.end();
    }

    @Operation(summary = "My phone's location while on duty (kept only inside the society, once a minute, 24 hours)")
    @PostMapping("/duty/location")
    public LocationAck location(@RequestBody LocationRequest request) {
        return dutyService.reportLocation(request.latitude(), request.longitude(), request.accuracyM());
    }

    @Operation(summary = "Guard desk: workers and the maintenance team, on duty or not")
    @GetMapping("/staff")
    public List<StaffAtGateResponse> staff() {
        return dutyService.staffAtGate();
    }

    @Operation(summary = "Guard desk: mark a staff member in at the gate (starts duty)")
    @PostMapping("/staff/{membershipId}/in")
    public StaffAtGateResponse staffIn(@PathVariable String membershipId) {
        return dutyService.guardMarkIn(membershipId);
    }

    @Operation(summary = "Guard desk: mark a staff member out at the gate (ends duty)")
    @PostMapping("/staff/{membershipId}/out")
    public StaffAtGateResponse staffOut(@PathVariable String membershipId) {
        return dutyService.guardMarkOut(membershipId);
    }

    @Operation(summary = "Maintenance team and Society Admin: workers on duty with their last location")
    @GetMapping("/workers/live")
    public WorkersLiveResponse workersLive() {
        return dutyService.workersLive();
    }

    @Operation(summary = "The society boundary used for duty and location")
    @GetMapping("/geofence")
    public GeofenceResponse geofence() {
        return dutyService.geofence();
    }

    @Operation(summary = "Society Admin: set the society boundary (centre and radius 50 to 2000 m)")
    @PutMapping("/geofence")
    public GeofenceResponse setGeofence(@RequestBody GeofenceRequest request) {
        return dutyService.setGeofence(request.latitude(), request.longitude(), request.radiusM());
    }
}
