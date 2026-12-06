package com.jannetai.backend.society.gate;

import com.jannetai.backend.society.SocietyContext.CurrentSociety;
import com.jannetai.backend.society.SocietyJdbc;
import com.jannetai.backend.society.audit.SocietyAudit;
import com.jannetai.backend.society.gate.GateStore.BlockRow;
import com.jannetai.backend.society.gate.dto.BlockResponse;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * The Society Admin's gate block list. A blocked mobile number or vehicle
 * number cannot be logged as a visitor, enter with a code or enter as a
 * resident vehicle (HTTP 409 with the reason); guards can see the list.
 */
@Service
public class BlocklistService {

    private final SocietyJdbc societyJdbc;
    private final GateStore store;
    private final GateAccess access;
    private final SocietyAudit audit;

    public BlocklistService(SocietyJdbc societyJdbc, GateStore store, GateAccess access, SocietyAudit audit) {
        this.societyJdbc = societyJdbc;
        this.store = store;
        this.access = access;
        this.audit = audit;
    }

    /** Active blocks (guard desk). */
    public List<BlockResponse> list() {
        access.requireDesk();
        return store.activeBlocks(societyJdbc.current()).stream().map(BlocklistService::toResponse).toList();
    }

    /** The Society Admin blocks a mobile number and/or a vehicle number. */
    public BlockResponse add(String personName, String phone, String vehiclePlate, String reason) {
        CurrentSociety society = access.requireAdmin();
        String cleanPhone = GateRules.cleanPhone(phone);
        String cleanPlate = GateRules.cleanPlate(vehiclePlate);
        if (cleanPhone == null && cleanPlate == null) {
            throw new IllegalArgumentException("Enter a mobile number or a vehicle number to block");
        }
        String name = personName == null || personName.isBlank() ? null : GateRules.cleanName(personName, "Name");
        String cleanReason = GateRules.optional(reason, 200, "Reason");
        if (cleanReason == null || cleanReason.length() < 3) {
            throw new IllegalArgumentException("Write why, so guards know");
        }
        NamedParameterJdbcTemplate db = societyJdbc.current();
        BlockRow row = new BlockRow(0, UUID.randomUUID().toString(), name, cleanPhone, cleanPlate, cleanReason,
                society.userId(), LocalDateTime.now());
        store.insertBlock(db, row);
        audit.record("BLOCK_ADDED", "BLOCK", row.publicId(), describe(row));
        return toResponse(store.findActiveBlock(db, row.publicId()).orElseThrow());
    }

    /** The Society Admin lifts a block. */
    public void remove(String blockPublicId) {
        access.requireAdmin();
        NamedParameterJdbcTemplate db = societyJdbc.current();
        BlockRow block = store.findActiveBlock(db, blockPublicId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Block not found"));
        store.removeBlock(db, block.id(), LocalDateTime.now());
        audit.record("BLOCK_LIFTED", "BLOCK", block.publicId(), describe(block));
    }

    /** For the audit log: who or what was blocked and why (the mobile number is shortened to its last 4 digits). */
    static String describe(BlockRow b) {
        StringBuilder d = new StringBuilder();
        if (b.personName() != null) {
            d.append(b.personName()).append(", ");
        }
        if (b.phone() != null) {
            d.append("mobile ending ").append(b.phone().substring(b.phone().length() - 4)).append(", ");
        }
        if (b.vehiclePlate() != null) {
            d.append(GateRules.displayPlate(b.vehiclePlate())).append(", ");
        }
        return d.append(b.reason()).toString();
    }

    static BlockResponse toResponse(BlockRow b) {
        return new BlockResponse(b.publicId(), b.personName(), b.phone(), b.vehiclePlate(),
                GateRules.displayPlate(b.vehiclePlate()), b.reason(), b.createdAt());
    }
}
