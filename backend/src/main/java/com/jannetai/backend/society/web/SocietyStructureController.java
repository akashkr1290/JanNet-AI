package com.jannetai.backend.society.web;

import com.jannetai.backend.society.SocietyStructureService;
import com.jannetai.backend.society.dto.BlockResponse;
import com.jannetai.backend.society.dto.BulkUnitsResult;
import com.jannetai.backend.society.dto.CreateBlockRequest;
import com.jannetai.backend.society.dto.CreateUnitRequest;
import com.jannetai.backend.society.dto.GenerateUnitsRequest;
import com.jannetai.backend.society.dto.ImportUnitsRequest;
import com.jannetai.backend.society.dto.UnitResponse;
import com.jannetai.backend.society.dto.UpdateBlockRequest;
import com.jannetai.backend.society.dto.UpdateUnitRequest;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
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

/**
 * Inside the current society (society token required): blocks and units.
 * Reading is open to every member; adding, changing and deleting is
 * for the Society Admin.
 */
@RestController
@RequestMapping("/api/v1/society")
@Tag(name = "Society structure", description = "JanNet Society: blocks and units of the current society")
public class SocietyStructureController {

    private final SocietyStructureService structureService;

    public SocietyStructureController(SocietyStructureService structureService) {
        this.structureService = structureService;
    }

    @GetMapping("/blocks")
    public List<BlockResponse> blocks() {
        return structureService.blocks();
    }

    @PostMapping("/blocks")
    @ResponseStatus(HttpStatus.CREATED)
    public BlockResponse createBlock(@Valid @RequestBody CreateBlockRequest request) {
        return structureService.createBlock(request);
    }

    @PutMapping("/blocks/{blockId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void updateBlock(@PathVariable("blockId") String blockId, @Valid @RequestBody UpdateBlockRequest request) {
        structureService.updateBlock(blockId, request);
    }

    /** Only an empty block (409 while it has units). */
    @DeleteMapping("/blocks/{blockId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteBlock(@PathVariable("blockId") String blockId) {
        structureService.deleteBlock(blockId);
    }

    @GetMapping("/units")
    public List<UnitResponse> units(@RequestParam(value = "blockId", required = false) String blockId,
                                    @RequestParam(value = "q", required = false) String query) {
        return structureService.units(blockId, query);
    }

    @PostMapping("/units")
    @ResponseStatus(HttpStatus.CREATED)
    public UnitResponse createUnit(@Valid @RequestBody CreateUnitRequest request) {
        return structureService.createUnit(request);
    }

    @PutMapping("/units/{unitId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void updateUnit(@PathVariable("unitId") String unitId, @Valid @RequestBody UpdateUnitRequest request) {
        structureService.updateUnit(unitId, request);
    }

    /** Only a unit without residents and open requests (409 otherwise). */
    @DeleteMapping("/units/{unitId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteUnit(@PathVariable("unitId") String unitId) {
        structureService.deleteUnit(unitId);
    }

    @PostMapping("/units/generate")
    public BulkUnitsResult generate(@Valid @RequestBody GenerateUnitsRequest request) {
        return structureService.generate(request);
    }

    @PostMapping("/units/import")
    public BulkUnitsResult importCsv(@Valid @RequestBody ImportUnitsRequest request) {
        return structureService.importCsv(request);
    }
}
