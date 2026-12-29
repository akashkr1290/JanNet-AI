package com.jannetai.backend.society.web;

import com.jannetai.backend.society.gate.SosService;
import com.jannetai.backend.society.gate.dto.RaiseSosRequest;
import com.jannetai.backend.society.gate.dto.ResolveSosRequest;
import com.jannetai.backend.society.gate.dto.SosResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Inside the current society: the panic button. */
@RestController
@RequestMapping("/api/v1/society/sos")
@Tag(name = "Society SOS", description = "JanNet Society: panic button alerts to guards and the Society Admin")
public class SosController {

    private final SosService sosService;

    public SosController(SosService sosService) {
        this.sosService = sosService;
    }

    @Operation(summary = "Raise an SOS (guards, the Society Admin and the people of my home are alerted at once)")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public SosResponse raise(@RequestBody(required = false) RaiseSosRequest request) {
        return sosService.raise(request == null ? null : request.message());
    }

    @Operation(summary = "Guards and Society Admin: open and recent alerts; others: their own")
    @GetMapping
    public List<SosResponse> list() {
        return sosService.list();
    }

    @PostMapping("/{alertId}/acknowledge")
    public SosResponse acknowledge(@PathVariable String alertId) {
        return sosService.acknowledge(alertId);
    }

    @PostMapping("/{alertId}/resolve")
    public SosResponse resolve(@PathVariable String alertId, @RequestBody(required = false) ResolveSosRequest request) {
        return sosService.resolve(alertId, request == null ? null : request.note());
    }
}
