package com.jannetai.backend.society.web;

import com.jannetai.backend.society.gate.VehicleService;
import com.jannetai.backend.society.gate.dto.AddVehicleRequest;
import com.jannetai.backend.society.gate.dto.GateEntryResponse;
import com.jannetai.backend.society.gate.dto.PlateReadResponse;
import com.jannetai.backend.society.gate.dto.VehicleCheckResponse;
import com.jannetai.backend.society.gate.dto.VehicleEnterRequest;
import com.jannetai.backend.society.gate.dto.VehicleResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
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

/** Inside the current society: residents' own vehicles and number plates at the gate. */
@RestController
@RequestMapping("/api/v1/society/gate/vehicles")
@Tag(name = "Society gate", description = "JanNet Society: visitors, approvals and the gate register")
public class VehicleController {

    private final VehicleService vehicleService;

    public VehicleController(VehicleService vehicleService) {
        this.vehicleService = vehicleService;
    }

    @Operation(summary = "Vehicles of my flats (Society Admin: every vehicle)")
    @GetMapping
    public List<VehicleResponse> list() {
        return vehicleService.list();
    }

    @Operation(summary = "Resident adds a vehicle of their flat (passes the gate without a request)")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public VehicleResponse add(@Valid @RequestBody AddVehicleRequest request) {
        return vehicleService.add(request.unitId(), request.plate(), request.vehicleType(), request.note());
    }

    @DeleteMapping("/{vehicleId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remove(@PathVariable String vehicleId) {
        vehicleService.remove(vehicleId);
    }

    @Operation(summary = "Guard: is this a resident's vehicle, is it blocked, is it inside now?")
    @GetMapping("/check")
    public VehicleCheckResponse check(@RequestParam("plate") String plate) {
        return vehicleService.check(plate);
    }

    @Operation(summary = "Guard: read the number from a photo of the plate (the photo is not stored)")
    @PostMapping(value = "/read-plate", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public PlateReadResponse readPlate(@RequestPart("photo") MultipartFile photo) {
        return vehicleService.readPlate(photo);
    }

    @Operation(summary = "Guard: a registered resident vehicle goes in (written in the register)")
    @PostMapping("/enter")
    @ResponseStatus(HttpStatus.CREATED)
    public GateEntryResponse enter(@Valid @RequestBody VehicleEnterRequest request) {
        return vehicleService.enter(request.plate());
    }
}
