package com.jannetai.backend.society;

import com.jannetai.backend.society.dto.BlockResponse;
import com.jannetai.backend.society.dto.BulkUnitsResult;
import com.jannetai.backend.society.dto.CreateBlockRequest;
import com.jannetai.backend.society.dto.CreateUnitRequest;
import com.jannetai.backend.society.dto.GenerateUnitsRequest;
import com.jannetai.backend.society.dto.ImportUnitsRequest;
import com.jannetai.backend.society.dto.UnitResponse;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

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
 * read them; only the Society Admin may add them, one at a time, with the
 * generator, or from a pasted list.
 */
@Service
public class SocietyStructureService {

    private static final int MAX_LIST = 1000;

    private final SocietyJdbc societyJdbc;

    public SocietyStructureService(SocietyJdbc societyJdbc) {
        this.societyJdbc = societyJdbc;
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

    /** Units, optionally of one block and/or whose label contains the text; at most 1000. */
    public List<UnitResponse> units(String blockPublicId, String query) {
        SocietyContext.require();
        String q = query == null ? "" : query.strip().replace("\\", "").replace("%", "").replace("_", "");
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("block", blockPublicId)
                .addValue("q", "%" + q + "%")
                .addValue("limit", MAX_LIST);
        return societyJdbc.current().query(
                "SELECT u.public_id, u.label, u.unit_type, u.floor, u.is_active, b.public_id AS block_id, "
                        + "b.name AS block_name FROM units u LEFT JOIN blocks b ON b.block_id = u.block_id "
                        + "WHERE (:block IS NULL OR b.public_id = :block) AND u.label LIKE :q "
                        + "ORDER BY b.sort_order, b.name, u.floor, u.label LIMIT :limit",
                params,
                (rs, i) -> new UnitResponse(rs.getString("public_id"), rs.getString("label"),
                        rs.getString("block_id"), rs.getString("block_name"), rs.getString("unit_type"),
                        rs.getObject("floor", Integer.class), rs.getBoolean("is_active")));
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
                request.floor(), true);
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
