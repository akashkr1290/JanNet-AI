package com.jannetai.backend.society.web;

import com.jannetai.backend.society.gate.BlocklistService;
import com.jannetai.backend.society.gate.dto.AddBlockRequest;
import com.jannetai.backend.society.gate.dto.BlockResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Inside the current society: people and vehicles the Society Admin blocked at the gate. */
@RestController
@RequestMapping("/api/v1/society/gate/blocklist")
@Tag(name = "Society gate", description = "JanNet Society: visitors, approvals and the gate register")
public class BlocklistController {

    private final BlocklistService blocklistService;

    public BlocklistController(BlocklistService blocklistService) {
        this.blocklistService = blocklistService;
    }

    @Operation(summary = "Active blocks (guards and Society Admin)")
    @GetMapping
    public List<BlockResponse> list() {
        return blocklistService.list();
    }

    @Operation(summary = "Society Admin blocks a mobile number and/or a vehicle number")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public BlockResponse add(@Valid @RequestBody AddBlockRequest request) {
        return blocklistService.add(request.personName(), request.phone(), request.vehiclePlate(), request.reason());
    }

    @DeleteMapping("/{blockId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remove(@PathVariable String blockId) {
        blocklistService.remove(blockId);
    }
}
