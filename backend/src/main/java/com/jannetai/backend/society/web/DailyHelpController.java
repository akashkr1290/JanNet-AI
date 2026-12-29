package com.jannetai.backend.society.web;

import com.jannetai.backend.society.workforce.DailyHelpService;
import com.jannetai.backend.society.workforce.dto.WorkforceDtos.AddHelperRequest;
import com.jannetai.backend.society.workforce.dto.WorkforceDtos.AttendanceResponse;
import com.jannetai.backend.society.workforce.dto.WorkforceDtos.DayRateRequest;
import com.jannetai.backend.society.workforce.dto.WorkforceDtos.GateHelperResponse;
import com.jannetai.backend.society.workforce.dto.WorkforceDtos.GatePassRequest;
import com.jannetai.backend.society.workforce.dto.WorkforceDtos.HelperResponse;
import com.jannetai.backend.society.workforce.dto.WorkforceDtos.NotifyRequest;
import com.jannetai.backend.society.workforce.dto.WorkforceDtos.StarsRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Inside the current society: maids, cooks, drivers and other daily help. */
@RestController
@RequestMapping("/api/v1/society/daily-help")
@Tag(name = "Society daily help", description = "JanNet Society: daily help of a flat, gate code, gate in/out and monthly attendance")
public class DailyHelpController {

    private final DailyHelpService dailyHelpService;

    public DailyHelpController(DailyHelpService dailyHelpService) {
        this.dailyHelpService = dailyHelpService;
    }

    @Operation(summary = "Resident: daily help of my flats")
    @GetMapping
    public List<HelperResponse> mine() {
        return dailyHelpService.mine();
    }

    @Operation(summary = "Resident: add daily help to my flat (an existing mobile number is linked, not added twice)")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public HelperResponse add(@RequestBody AddHelperRequest request) {
        return dailyHelpService.add(request.unitId(), request.name(), request.phone(), request.kind());
    }

    @Operation(summary = "Resident: this person no longer works in my flat")
    @DeleteMapping("/{helperId}/flats/{unitId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remove(@PathVariable String helperId, @PathVariable String unitId) {
        dailyHelpService.removeFromFlat(helperId, unitId);
    }

    @Operation(summary = "Resident: turn in/out notifications for this person on or off for my flat")
    @PutMapping("/{helperId}/flats/{unitId}/notify")
    public HelperResponse notify(@PathVariable String helperId, @PathVariable String unitId,
                                 @RequestBody NotifyRequest request) {
        return dailyHelpService.setNotify(helperId, unitId, request.alertsOn());
    }

    @Operation(summary = "Resident: what my flat pays for one day (null = not set)")
    @PutMapping("/{helperId}/flats/{unitId}/day-rate")
    public HelperResponse dayRate(@PathVariable String helperId, @PathVariable String unitId,
                                  @RequestBody DayRateRequest request) {
        return dailyHelpService.setDayRate(helperId, unitId, request.dayRate());
    }

    @Operation(summary = "Resident: give 1 to 5 stars")
    @PutMapping("/{helperId}/rating")
    public HelperResponse rate(@PathVariable String helperId, @RequestBody StarsRequest request) {
        return dailyHelpService.rate(helperId, request.stars());
    }

    @Operation(summary = "Resident: gate pass for things this person may take out on one day")
    @PostMapping("/{helperId}/flats/{unitId}/passes")
    @ResponseStatus(HttpStatus.CREATED)
    public HelperResponse addPass(@PathVariable String helperId, @PathVariable String unitId,
                                  @RequestBody GatePassRequest request) {
        return dailyHelpService.addPass(helperId, unitId, request.items(), request.validOn());
    }

    @PostMapping("/passes/{passId}/cancel")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void cancelPass(@PathVariable String passId) {
        dailyHelpService.cancelPass(passId);
    }

    @Operation(summary = "Days present in one month (month=2026-12, default this month)")
    @GetMapping("/{helperId}/attendance")
    public AttendanceResponse attendance(@PathVariable String helperId, @RequestParam(required = false) String month) {
        return dailyHelpService.attendance(helperId, month);
    }

    @Operation(summary = "Guard desk: find daily help by 6-digit gate code or name")
    @GetMapping("/gate")
    public List<GateHelperResponse> lookup(@RequestParam("q") String query) {
        return dailyHelpService.lookup(query);
    }

    @Operation(summary = "Guard desk: daily help inside now")
    @GetMapping("/inside")
    public List<GateHelperResponse> inside() {
        return dailyHelpService.insideNow();
    }

    @Operation(summary = "Guard desk: mark in (the flats are told)")
    @PostMapping("/{helperId}/in")
    public GateHelperResponse markIn(@PathVariable String helperId) {
        return dailyHelpService.markIn(helperId);
    }

    @Operation(summary = "Guard desk: mark out (the flats are told)")
    @PostMapping("/{helperId}/out")
    public GateHelperResponse markOut(@PathVariable String helperId) {
        return dailyHelpService.markOut(helperId);
    }
}
