package com.jannetai.backend.society;

import com.jannetai.backend.society.SocietyContext.CurrentSociety;
import com.jannetai.backend.society.audit.SocietyAudit;
import com.jannetai.backend.society.dto.BlockResponse;
import com.jannetai.backend.society.dto.BulkUnitsResult;
import com.jannetai.backend.society.dto.CreateBlockRequest;
import com.jannetai.backend.society.dto.CreateUnitRequest;
import com.jannetai.backend.society.dto.GenerateUnitsRequest;
import com.jannetai.backend.society.dto.ImportUnitsRequest;
import com.jannetai.backend.society.dto.UnitResponse;
import com.jannetai.backend.society.dto.UpdateBlockRequest;
import com.jannetai.backend.society.dto.UpdateUnitRequest;
import com.jannetai.backend.society.entity.MembershipStatus;
import com.jannetai.backend.society.entity.SocietyRole;
import com.jannetai.backend.society.repository.SocietyMembershipRepository;
import com.jannetai.backend.society.repository.SocietyMembershipRepository.UnitPeople;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The current society's blocks and units (its own database). Every member may
 * read them; only the Society Admin may add them (one at a time, with the
 * generator, or from a list), change them and delete them.
 *
 * <p>A block with units and a unit with residents or open join requests cannot
 * be deleted. Complaints, visitor records and the gate register of a deleted
 * unit stay: they hold the unit's number themselves.
 */
@Service
public class SocietyStructureService {

    private static final int MAX_LIST = 1000;
    /** Value of blockId that asks for the units without a block. */
    static final String NO_BLOCK = "none";

    private final SocietyJdbc societyJdbc;
    private final SocietyMembershipRepository membershipRepository;
    private final SocietyAudit audit;

    public SocietyStructureService(SocietyJdbc societyJdbc, SocietyMembershipRepository membershipRepository,
                                   SocietyAudit audit) {
        this.societyJdbc = societyJdbc;
        this.membershipRepository = membershipRepository;
        this.audit = audit;
    }

    public List<BlockResponse> blocks() {
        SocietyContext.require();
        return societyJdbc.current().query(
                "SELECT b.public_id, b.name, b.kind, COUNT(u.unit_id) AS unit_count FROM blocks b "
                        + "LEFT JOIN units u ON u.block_id = b.block_id "
                        + "GROUP BY b.block_id, b.public_id, b.name, b.kind, b.sort_order "
                        + "ORDER BY b.sort_order, b.name",
                Map.of(),
                (rs, i) -> new BlockResponse(rs.getString("public_id"), rs.getString("name"), rs.getString("kind"),
                        rs.getInt("unit_count")));
    }

    public BlockResponse createBlock(CreateBlockRequest request) {
        SocietyPermissions.requireAdmin();
        String id = UUID.randomUUID().toString();
        String kind = request.kind() == null ? "TOWER" : request.kind();
        try {
            societyJdbc.current().update("INSERT INTO blocks (public_id, name, kind) VALUES (:id, :name, :kind)",
                    new MapSqlParameterSource().addValue("id", id).addValue("name", request.name().strip())
                            .addValue("kind", kind));
        } catch (DuplicateKeyException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A block with this name already exists");
        }
        return new BlockResponse(id, request.name().strip(), kind, 0);
    }

    public void updateBlock(String blockPublicId, UpdateBlockRequest request) {
        SocietyPermissions.requireAdmin();
        String name = request.name().strip();
        String before = societyJdbc.inTransaction(db -> {
            String old = blockNameForUpdate(db, blockPublicId);
            try {
                db.update("UPDATE blocks SET name = :name, kind = :kind WHERE public_id = :id",
                        new MapSqlParameterSource("id", blockPublicId).addValue("name", name)
                                .addValue("kind", request.kind()));
            } catch (DuplicateKeyException ex) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "A block with this name already exists");
            }
            return old;
        });
        audit.record("STRUCTURE_BLOCK_CHANGED", "BLOCK", blockPublicId, changed(before, name));
    }

    /** Deletes an empty block. Its flats must be deleted or moved first. */
    public void deleteBlock(String blockPublicId) {
        SocietyPermissions.requireAdmin();
        String name = societyJdbc.inTransaction(db -> {
            String old = blockNameForUpdate(db, blockPublicId);
            try {
                db.update("DELETE FROM blocks WHERE public_id = :id", Map.of("id", blockPublicId));
            } catch (DataIntegrityViolationException ex) { // units.block_id is ON DELETE RESTRICT
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "This block still has units. Delete them or move them to another block first");
            }
            return old;
        });
        audit.record("STRUCTURE_BLOCK_DELETED", "BLOCK", blockPublicId, name);
    }

    /** Units, optionally of one block (or "none") and/or whose label contains the text; at most 1000. */
    public List<UnitResponse> units(String blockPublicId, String query) {
        CurrentSociety society = SocietyContext.require();
        boolean admin = society.hasRole(SocietyRole.SOCIETY_ADMIN);
        Map<String, Integer> residents = admin ? people(society, MembershipStatus.APPROVED) : Map.of();
        Map<String, Integer> waiting = admin ? people(society, MembershipStatus.PENDING) : Map.of();
        boolean noBlock = NO_BLOCK.equalsIgnoreCase(blockPublicId);
        String q = query == null ? "" : query.strip().replace("\\", "").replace("%", "").replace("_", "");
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("block", noBlock || blockPublicId == null || blockPublicId.isBlank() ? null : blockPublicId)
                .addValue("q", "%" + q + "%")
                .addValue("limit", MAX_LIST);
        return societyJdbc.current().query(
                "SELECT u.public_id, u.label, u.unit_type, u.floor, u.is_active, b.public_id AS block_id, "
                        + "b.name AS block_name FROM units u LEFT JOIN blocks b ON b.block_id = u.block_id "
                        + "WHERE (:block IS NULL OR b.public_id = :block) " + (noBlock ? "AND u.block_id IS NULL " : "")
                        + "AND u.label LIKE :q "
                        + "ORDER BY b.sort_order, b.name, u.floor, u.label LIMIT :limit",
                params,
                (rs, i) -> new UnitResponse(rs.getString("public_id"), rs.getString("label"),
                        rs.getString("block_id"), rs.getString("block_name"), rs.getString("unit_type"),
                        rs.getObject("floor", Integer.class), rs.getBoolean("is_active"),
                        admin ? residents.getOrDefault(rs.getString("public_id"), 0) : null,
                        admin ? waiting.getOrDefault(rs.getString("public_id"), 0) : null));
    }

    public UnitResponse createUnit(CreateUnitRequest request) {
        SocietyPermissions.requireAdmin();
        NamedParameterJdbcTemplate db = societyJdbc.current();
        Long blockId = request.blockId() == null || request.blockId().isBlank() ? null : blockId(db, request.blockId());
        String id = UUID.randomUUID().toString();
        String type = request.unitType() == null ? "FLAT" : request.unitType();
        try {
            db.update("INSERT INTO units (public_id, block_id, label, unit_type, floor) "
                            + "VALUES (:id, :block, :label, :type, :floor)",
                    new MapSqlParameterSource().addValue("id", id).addValue("block", blockId)
                            .addValue("label", request.label().strip()).addValue("type", type)
                            .addValue("floor", request.floor()));
        } catch (DuplicateKeyException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This flat number already exists");
        }
        return new UnitResponse(id, request.label().strip(), blockId == null ? null : request.blockId(), null, type,
                request.floor(), true, 0, 0);
    }

    /**
     * Changes one unit. A new number is also shown in the lists that are in
     * use (members, vehicles, daily help, active guest codes, complaints, bills);
     * the gate register keeps the number it was written with.
     */
    public void updateUnit(String unitPublicId, UpdateUnitRequest request) {
        CurrentSociety society = SocietyPermissions.requireAdmin();
        String label = request.label().strip();
        String before = societyJdbc.inTransaction(db -> {
            String old = unitLabelForUpdate(db, unitPublicId);
            Long blockId = request.blockId() == null || request.blockId().isBlank()
                    ? null : blockId(db, request.blockId());
            MapSqlParameterSource params = new MapSqlParameterSource("id", unitPublicId).addValue("block", blockId)
                    .addValue("label", label).addValue("type", request.unitType()).addValue("floor", request.floor());
            try {
                db.update("UPDATE units SET block_id = :block, label = :label, unit_type = :type, floor = :floor "
                        + "WHERE public_id = :id", params);
            } catch (DuplicateKeyException ex) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "This flat number already exists");
            }
            if (!old.equals(label)) {
                db.update("UPDATE resident_vehicles SET unit_label = :label WHERE unit_public_id = :id", params);
                db.update("UPDATE amenity_bookings SET unit_label = :label WHERE unit_public_id = :id", params);
                db.update("UPDATE move_requests SET unit_label = :label WHERE unit_public_id = :id AND status = 'WAITING'",
                        params);
                db.update("UPDATE daily_helper_units SET unit_label = :label WHERE unit_public_id = :id", params);
                db.update("UPDATE visitor_passes SET unit_label = :label WHERE unit_public_id = :id AND status = 'ACTIVE'",
                        params);
                // updated_at is kept: nothing happened to the complaint itself.
                db.update("UPDATE complaints SET unit_label = :label, updated_at = updated_at WHERE unit_public_id = :id",
                        params);
                db.update("UPDATE bills SET unit_label = :label, updated_at = updated_at WHERE unit_public_id = :id", params);
                membershipRepository.changeUnitLabel(society.societyId(), unitPublicId, label);
            }
            return old;
        });
        audit.record("UNIT_CHANGED", "UNIT", unitPublicId, changed(before, label));
    }

    /** Deletes a unit nobody lives in, with its vehicle list, daily help links and active guest codes. Paid bills stay for the accounts. */
    public void deleteUnit(String unitPublicId) {
        CurrentSociety society = SocietyPermissions.requireAdmin();
        String label = societyJdbc.inTransaction(db -> {
            String old = unitLabelForUpdate(db, unitPublicId);
            if (membershipRepository.countBySociety_SocietyIdAndUnitPublicIdAndStatus(society.societyId(),
                    unitPublicId, MembershipStatus.APPROVED) > 0) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Somebody lives in this unit. Remove its residents first");
            }
            if (membershipRepository.countBySociety_SocietyIdAndUnitPublicIdAndStatus(society.societyId(),
                    unitPublicId, MembershipStatus.PENDING) > 0) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Somebody asked to join this unit. Decide the request first");
            }
            MapSqlParameterSource id = new MapSqlParameterSource("id", unitPublicId)
                    .addValue("now", LocalDateTime.now());
            Integer open = db.queryForObject("SELECT COUNT(*) FROM bills WHERE unit_public_id = :id "
                    + "AND status IN ('DUE', 'CHECK')", id, Integer.class);
            if (open != null && open > 0) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "This unit has unpaid bills. Enter the payment or cancel them first");
            }
            db.update("DELETE FROM bills WHERE unit_public_id = :id AND status = 'DRAFT'", id);
            db.update("DELETE FROM billing_unit_amounts WHERE unit_public_id = :id", id);
            db.update("DELETE FROM resident_vehicles WHERE unit_public_id = :id", id);
            db.update("DELETE FROM daily_helper_units WHERE unit_public_id = :id", id);
            db.update("UPDATE visitor_passes SET status = 'CANCELLED', cancelled_at = :now "
                    + "WHERE unit_public_id = :id AND status = 'ACTIVE'", id);
            db.update("DELETE FROM units WHERE public_id = :id", id);
            return old;
        });
        audit.record("UNIT_DELETED", "UNIT", unitPublicId, label);
    }

    /** Creates many units in one transaction; labels that already exist are skipped. */
    public BulkUnitsResult generate(GenerateUnitsRequest request) {
        SocietyPermissions.requireAdmin();
        List<UnitLabelGenerator.Unit> units = switch (request.mode()) {
            case FLOORS -> UnitLabelGenerator.floors(request.prefix(), required(request.fromFloor(), "From floor"),
                    required(request.toFloor(), "To floor"), required(request.unitsPerFloor(), "Flats per floor"));
            case SERIES -> UnitLabelGenerator.series(request.prefix(), required(request.startNumber(), "Start number"),
                    required(request.endNumber(), "End number"));
        };
        String type = request.unitType() != null ? request.unitType()
                : request.mode() == UnitLabelGenerator.Mode.SERIES ? "VILLA" : "FLAT";
        return societyJdbc.inTransaction(db -> {
            Long blockId = request.blockId() == null || request.blockId().isBlank()
                    ? null : blockId(db, request.blockId());
            Set<String> existing = existingLabels(db);
            List<SqlParameterSource> rows = new ArrayList<>();
            int skipped = 0;
            for (UnitLabelGenerator.Unit unit : units) {
                if (!existing.add(unit.label().toUpperCase(Locale.ROOT))) {
                    skipped++;
                    continue;
                }
                rows.add(unitRow(blockId, unit.label(), type, unit.floor()));
            }
            insertUnits(db, rows);
            return new BulkUnitsResult(rows.size(), skipped, 0, List.of());
        });
    }

    /** Imports a pasted list. With any problem in the list nothing is saved and every problem is returned. */
    public BulkUnitsResult importCsv(ImportUnitsRequest request) {
        SocietyPermissions.requireAdmin();
        UnitCsvParser.Result parsed = UnitCsvParser.parse(request.csv());
        if (!parsed.ok()) {
            List<String> errors = parsed.errors().size() > 50 ? parsed.errors().subList(0, 50) : parsed.errors();
            return new BulkUnitsResult(0, 0, 0, List.copyOf(errors));
        }
        return societyJdbc.inTransaction(db -> {
            Map<String, Long> blocks = blockIdsByName(db);
            int blocksCreated = 0;
            for (UnitCsvParser.Row row : parsed.rows()) {
                String key = row.block().toUpperCase(Locale.ROOT);
                if (!row.block().isEmpty() && !blocks.containsKey(key)) {
                    db.update("INSERT INTO blocks (public_id, name, kind) VALUES (:id, :name, 'TOWER')",
                            new MapSqlParameterSource().addValue("id", UUID.randomUUID().toString())
                                    .addValue("name", row.block()));
                    blocks.put(key, db.queryForObject("SELECT block_id FROM blocks WHERE name = :name",
                            Map.of("name", row.block()), Long.class));
                    blocksCreated++;
                }
            }
            Set<String> existing = existingLabels(db);
            List<SqlParameterSource> rows = new ArrayList<>();
            int skipped = 0;
            for (UnitCsvParser.Row row : parsed.rows()) {
                if (!existing.add(row.label().toUpperCase(Locale.ROOT))) {
                    skipped++;
                    continue;
                }
                Long blockId = row.block().isEmpty() ? null : blocks.get(row.block().toUpperCase(Locale.ROOT));
                rows.add(unitRow(blockId, row.label(), row.type(), row.floor()));
            }
            insertUnits(db, rows);
            return new BulkUnitsResult(rows.size(), skipped, blocksCreated, List.of());
        });
    }

    private Map<String, Integer> people(CurrentSociety society, MembershipStatus status) {
        Map<String, Integer> counts = new HashMap<>();
        for (UnitPeople unit : membershipRepository.countPeoplePerUnit(society.societyId(), status)) {
            counts.put(unit.getUnitId(), (int) unit.getPeople());
        }
        return counts;
    }

    private static String changed(String before, String after) {
        return before.equals(after) ? after : before + " -> " + after;
    }

    private static String blockNameForUpdate(NamedParameterJdbcTemplate db, String blockPublicId) {
        return db.queryForList("SELECT name FROM blocks WHERE public_id = :id FOR UPDATE",
                        Map.of("id", blockPublicId), String.class).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Block not found"));
    }

    private static String unitLabelForUpdate(NamedParameterJdbcTemplate db, String unitPublicId) {
        return db.queryForList("SELECT label FROM units WHERE public_id = :id FOR UPDATE",
                        Map.of("id", unitPublicId), String.class).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Unit not found"));
    }

    private static int required(Integer value, String name) {
        if (value == null) {
            throw new IllegalArgumentException(name + " is required");
        }
        return value;
    }

    private static Long blockId(NamedParameterJdbcTemplate db, String blockPublicId) {
        List<Long> ids = db.queryForList("SELECT block_id FROM blocks WHERE public_id = :id",
                Map.of("id", blockPublicId), Long.class);
        if (ids.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Block not found");
        }
        return ids.get(0);
    }

    private static Map<String, Long> blockIdsByName(NamedParameterJdbcTemplate db) {
        Map<String, Long> blocks = new HashMap<>();
        db.query("SELECT block_id, name FROM blocks", Map.of(),
                rs -> {
                    blocks.put(rs.getString("name").toUpperCase(Locale.ROOT), rs.getLong("block_id"));
                });
        return blocks;
    }

    private static Set<String> existingLabels(NamedParameterJdbcTemplate db) {
        Set<String> labels = new HashSet<>();
        for (String label : db.queryForList("SELECT label FROM units", Map.of(), String.class)) {
            labels.add(label.toUpperCase(Locale.ROOT));
        }
        return labels;
    }

    private static SqlParameterSource unitRow(Long blockId, String label, String type, Integer floor) {
        return new MapSqlParameterSource().addValue("id", UUID.randomUUID().toString()).addValue("block", blockId)
                .addValue("label", label).addValue("type", type).addValue("floor", floor);
    }

    private static void insertUnits(NamedParameterJdbcTemplate db, List<SqlParameterSource> rows) {
        if (!rows.isEmpty()) {
            db.batchUpdate("INSERT INTO units (public_id, block_id, label, unit_type, floor) "
                    + "VALUES (:id, :block, :label, :type, :floor)", rows.toArray(new SqlParameterSource[0]));
        }
    }
}
