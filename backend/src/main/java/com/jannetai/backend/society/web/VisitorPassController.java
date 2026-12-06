package com.jannetai.backend.society.web;

import com.jannetai.backend.society.gate.VisitorPassService;
import com.jannetai.backend.society.gate.dto.CreatePassRequest;
import com.jannetai.backend.society.gate.dto.GateEntryResponse;
import com.jannetai.backend.society.gate.dto.PassResponse;
import com.jannetai.backend.society.gate.dto.UsePassRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Inside the current society: one-time visitor codes (residents make them, guards use them). */
@RestController
@RequestMapping("/api/v1/society/gate/passes")
@Tag(name = "Society gate", description = "JanNet Society: visitors, approvals and the gate register")
public class VisitorPassController {

    private final VisitorPassService passService;

    public VisitorPassController(VisitorPassService passService) {
        this.passService = passService;
    }

    @Operation(summary = "Resident pre-approves a guest: a one-time 6-digit code for a time window")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PassResponse create(@Valid @RequestBody CreatePassRequest request) {
        return passService.create(request);
    }

    @Operation(summary = "Resident: my codes of the last 30 days")
    @GetMapping
    public List<PassResponse> mine() {
        return passService.mine();
    }

    @PostMapping("/{passId}/cancel")
    public PassResponse cancel(@PathVariable String passId) {
        return passService.cancel(passId);
    }

    @Operation(summary = "Guard: what a code is for (404 when it does not work now)")
    @GetMapping("/check")
    public PassResponse check(@RequestParam("code") String code) {
        return passService.check(code);
    }

    @Operation(summary = "Guard: let the guest in with the code (used once; the resident is told)")
    @PostMapping("/use")
    @ResponseStatus(HttpStatus.CREATED)
    public GateEntryResponse use(@Valid @RequestBody UsePassRequest request) {
        return passService.use(request.code(), request.vehiclePlate());
    }
}
