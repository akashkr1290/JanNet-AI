package com.jannetai.backend.society.gate;

import com.jannetai.backend.client.ai.AiPlateReadResult;
import com.jannetai.backend.client.ai.AiServiceCallException;
import com.jannetai.backend.client.ai.AiServiceClient;
import com.jannetai.backend.config.AiServiceProperties;
import com.jannetai.backend.society.SocietyContext;
import com.jannetai.backend.society.SocietyContext.CurrentSociety;
import com.jannetai.backend.society.SocietyJdbc;
import com.jannetai.backend.society.entity.HomeRight;
import com.jannetai.backend.society.entity.SocietyMembership;
import com.jannetai.backend.society.entity.SocietyRole;
import com.jannetai.backend.society.gate.GateStore.EntryRow;
import com.jannetai.backend.society.gate.GateStore.NewEntry;
import com.jannetai.backend.society.gate.GateStore.VehicleRow;
import com.jannetai.backend.society.gate.dto.GateEntryResponse;
import com.jannetai.backend.society.gate.dto.PlateReadResponse;
import com.jannetai.backend.society.gate.dto.VehicleCheckResponse;
import com.jannetai.backend.society.gate.dto.VehicleResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

/**
 * Residents' own vehicles and number plates at the gate. Residents list their
 * flat's vehicles; at the gate the guard types or photographs the number, and
 * a registered vehicle goes in without asking the flat. Every vehicle in and
 * out is still written in the register. The plate photo is only read
 * (ai-service OCR) and never stored.
 */
@Service
public class VehicleService {

    private static final Logger log = LoggerFactory.getLogger(VehicleService.class);
    static final int MAX_PER_FLAT = 6;

    private final SocietyJdbc societyJdbc;
    private final GateStore store;
    private final GateAccess access;
    private final GateService gateService;
    private final GateMedia media;
    private final AiServiceClient aiServiceClient;
    private final AiServiceProperties aiServiceProperties;

    public VehicleService(SocietyJdbc societyJdbc, GateStore store, GateAccess access, GateService gateService,
                          GateMedia media, AiServiceClient aiServiceClient, AiServiceProperties aiServiceProperties) {
        this.societyJdbc = societyJdbc;
        this.store = store;
        this.access = access;
        this.gateService = gateService;
        this.media = media;
        this.aiServiceClient = aiServiceClient;
        this.aiServiceProperties = aiServiceProperties;
    }

    // ---- residents ----

    /** Vehicles of the flats my household runs; the Society Admin sees every vehicle of the society. */
    public List<VehicleResponse> list() {
        CurrentSociety society = SocietyContext.require();
        NamedParameterJdbcTemplate db = societyJdbc.current();
        List<VehicleRow> rows = society.hasRole(SocietyRole.SOCIETY_ADMIN)
                ? store.allVehicles(db, 5000)
                : store.vehiclesForUnits(db, access.myHomes(society).keySet());
        return rows.stream().map(VehicleService::toResponse).toList();
    }

    /** A resident adds a vehicle of their own flat. */
    public VehicleResponse add(String unitPublicId, String plate, String vehicleType, String note) {
        CurrentSociety society = SocietyContext.require();
        SocietyMembership flat = access.requireMyHome(society, unitPublicId, HomeRight.MANAGE_HELP);
        String clean = GateRules.cleanPlate(plate);
        if (clean == null) {
            throw new IllegalArgumentException("Enter the vehicle number, for example UP32AB1234");
        }
        String type = GateRules.cleanVehicleType(vehicleType == null ? "CAR" : vehicleType, true);
        String cleanNote = GateRules.optional(note, 60, "Note");
        NamedParameterJdbcTemplate db = societyJdbc.current();
        if (store.vehiclesForUnits(db, List.of(flat.getUnitPublicId())).size() >= MAX_PER_FLAT) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "A flat can list at most " + MAX_PER_FLAT + " vehicles. Remove one first.");
        }
        VehicleRow row = new VehicleRow(0, UUID.randomUUID().toString(), flat.getUnitPublicId(), flat.getUnitLabel(),
                clean, type, cleanNote, society.userId(), LocalDateTime.now());
        if (!store.insertVehicle(db, row)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "This vehicle number is already listed in the society. Ask the Society Admin if it is wrong.");
        }
        return toResponse(store.findVehicle(db, row.publicId()).orElseThrow());
    }

    /** A resident of that flat, or the Society Admin, removes a vehicle. */
    public void remove(String vehiclePublicId) {
        CurrentSociety society = SocietyContext.require();
        NamedParameterJdbcTemplate db = societyJdbc.current();
        VehicleRow v = store.findVehicle(db, vehiclePublicId)
                .filter(row -> society.hasRole(SocietyRole.SOCIETY_ADMIN)
                        || access.myHomeIds(society, HomeRight.MANAGE_HELP).contains(row.unitPublicId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Vehicle not found"));
        store.deleteVehicle(db, v.id());
    }

    // ---- guard desk ----

    /** What the guard should know about a vehicle number. */
    public VehicleCheckResponse check(String plate) {
        CurrentSociety society = access.requireDesk();
        String clean = GateRules.cleanPlate(plate);
        if (clean == null) {
            throw new IllegalArgumentException("Enter the vehicle number, for example UP32AB1234");
        }
        return check(society, societyJdbc.current(), clean);
    }

    /** Reads the number from the guard's photo (not stored), then checks it. */
    public PlateReadResponse readPlate(MultipartFile photo) {
        CurrentSociety society = access.requireDesk();
        MultipartFile clean = media.validate(photo);
        if (clean == null) {
            throw new IllegalArgumentException("Take a photo of the number plate");
        }
        if (!aiServiceProperties.isEnabled()) {
            return new PlateReadResponse("UNAVAILABLE", 0, null);
        }
        AiPlateReadResult result;
        try {
            result = aiServiceClient.readNumberPlate(Base64.getEncoder().encodeToString(clean.getBytes()));
        } catch (AiServiceCallException | IllegalStateException | IOException e) {
            log.warn("Gate plate reading failed ({}); the guard types the number",
                    e instanceof AiServiceCallException ace ? ace.getErrorCode() : e.getClass().getSimpleName());
            return new PlateReadResponse("UNAVAILABLE", 0, null);
        }
        if (!result.found()) {
            return new PlateReadResponse("OCR_UNAVAILABLE".equals(result.status()) ? "UNAVAILABLE" : "NO_PLATE", 0, null);
        }
        String plate;
        try {
            plate = GateRules.cleanPlate(result.plate());
        } catch (IllegalArgumentException e) {
            return new PlateReadResponse("NO_PLATE", 0, null);
        }
        return new PlateReadResponse("FOUND", result.confidence(), check(society, societyJdbc.current(), plate));
    }

    /** A registered resident vehicle goes in; it is written in the register. */
    public GateEntryResponse enter(String plate) {
        CurrentSociety society = access.requireDesk();
        NamedParameterJdbcTemplate db = societyJdbc.current();
        String clean = GateRules.cleanPlate(plate);
        VehicleRow v = clean == null ? null : store.findVehicleByPlate(db, clean).orElse(null);
        if (v == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND,
                    "This is not a resident's vehicle. Log it as a visitor and ask the flat.");
        }
        gateService.checkNotBlocked(db, null, clean);
        if (store.insideWithPlate(db, clean).isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "This vehicle is already inside. Mark its exit first.");
        }
        LocalDateTime now = LocalDateTime.now();
        String publicId = UUID.randomUUID().toString();
        store.insertEntry(db, new NewEntry(publicId, "RESIDENT", "Resident vehicle", null, 1, clean, v.vehicleType(),
                null, v.unitPublicId(), v.unitLabel(), GateStatus.INSIDE, "OWN_VEHICLE", null, null, society.userId(),
                access.personName(society.userId()), now, now));
        return gateService.detail(publicId);
    }

    VehicleCheckResponse check(CurrentSociety society, NamedParameterJdbcTemplate db, String plate) {
        VehicleResponse resident = store.findVehicleByPlate(db, plate).map(VehicleService::toResponse).orElse(null);
        EntryRow inside = store.insideWithPlate(db, plate).orElse(null);
        GateEntryResponse insideEntry = inside == null ? null : gateService.toResponse(gateService.view(society), inside);
        return new VehicleCheckResponse(plate, GateRules.displayPlate(plate), resident,
                gateService.blockedReason(db, null, plate), insideEntry);
    }

    public static VehicleResponse toResponse(VehicleRow v) {
        return new VehicleResponse(v.publicId(), v.unitPublicId(), v.unitLabel(), v.plate(),
                GateRules.displayPlate(v.plate()), v.vehicleType(), v.note(), v.createdAt());
    }
}
