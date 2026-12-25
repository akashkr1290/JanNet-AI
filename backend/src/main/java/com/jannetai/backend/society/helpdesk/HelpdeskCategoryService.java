package com.jannetai.backend.society.helpdesk;

import com.jannetai.backend.society.SocietyJdbc;
import com.jannetai.backend.society.SocietyPermissions;
import com.jannetai.backend.society.audit.SocietyAudit;
import com.jannetai.backend.society.helpdesk.dto.HelpdeskCategoryResponse;
import com.jannetai.backend.society.helpdesk.dto.SaveCategoryRequest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * The Society Admin adds, changes and removes helpdesk categories (the work a
 * worker can be given). A category that was ever used stays in the database,
 * switched off, so old complaints keep their category; adding the same name
 * again switches it on.
 *
 * <p>OTHER always stays and keeps its name: it takes everything that fits
 * nowhere else.
 */
@Service
public class HelpdeskCategoryService {

    static final int MAX_CATEGORIES = 20;
    static final String OTHER = "OTHER";
    /** After the eight built-in categories, before "Other" (80). */
    private static final int SORT_ORDER = 75;

    private final SocietyJdbc societyJdbc;
    private final HelpdeskStore store;
    private final SocietyAudit audit;

    public HelpdeskCategoryService(SocietyJdbc societyJdbc, HelpdeskStore store, SocietyAudit audit) {
        this.societyJdbc = societyJdbc;
        this.store = store;
        this.audit = audit;
    }

    public HelpdeskCategoryResponse add(SaveCategoryRequest request) {
        SocietyPermissions.requireAdmin();
        String name = clean(request.name());
        HelpdeskCategoryResponse added = societyJdbc.inTransaction(db -> {
            lockList(db);
            requireFreeName(db, name, null);
            if (store.categories(db).size() >= MAX_CATEGORIES) {
                throw conflict("A society can have at most " + MAX_CATEGORIES + " categories");
            }
            MapSqlParameterSource params = new MapSqlParameterSource("name", name)
                    .addValue("hours", request.slaHours()).addValue("sort", SORT_ORDER);
            String code = db.query("SELECT code FROM helpdesk_categories WHERE name = :name AND is_active = FALSE "
                    + "ORDER BY updated_at DESC, code LIMIT 1", params, (rs, i) -> rs.getString("code"))
                    .stream().findFirst().orElse(null);
            if (code == null) {
                code = "C_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase(Locale.ROOT);
                db.update("INSERT INTO helpdesk_categories (code, name, sla_hours, sort_order) "
                        + "VALUES (:code, :name, :hours, :sort)", params.addValue("code", code));
            } else {
                db.update("UPDATE helpdesk_categories SET name = :name, sla_hours = :hours, is_active = TRUE "
                        + "WHERE code = :code", params.addValue("code", code));
            }
            return new HelpdeskCategoryResponse(code, name, request.slaHours());
        });
        audit.record("CATEGORY_ADDED", "CATEGORY", added.code(), describe(added));
        return added;
    }

    /** New name and time limit. The limit counts for complaints filed or reopened from now on. */
    public HelpdeskCategoryResponse change(String code, SaveCategoryRequest request) {
        SocietyPermissions.requireAdmin();
        String name = clean(request.name());
        HelpdeskCategoryResponse changed = new HelpdeskCategoryResponse(code, name, request.slaHours());
        HelpdeskCategoryResponse before = societyJdbc.inTransaction(db -> {
            lockList(db);
            HelpdeskCategoryResponse old = active(db, code);
            if (code.equals(OTHER) && !name.equals(old.name())) {
                throw conflict("This category keeps its name. It takes everything that fits nowhere else");
            }
            requireFreeName(db, name, code);
            db.update("UPDATE helpdesk_categories SET name = :name, sla_hours = :hours WHERE code = :code",
                    new MapSqlParameterSource("name", name).addValue("hours", request.slaHours())
                            .addValue("code", code));
            return old;
        });
        if (!before.equals(changed)) {
            audit.record("CATEGORY_CHANGED", "CATEGORY", code, describe(before) + " -> " + describe(changed));
        }
        return changed;
    }

    /** Switches a category off and takes it from every worker. Not while somebody still works on one of its complaints. */
    public void remove(String code) {
        SocietyPermissions.requireAdmin();
        HelpdeskCategoryResponse removed = societyJdbc.inTransaction(db -> {
            lockList(db);
            HelpdeskCategoryResponse old = active(db, code);
            if (code.equals(OTHER)) {
                throw conflict("This category stays. It takes everything that fits nowhere else");
            }
            Integer open = db.queryForObject("SELECT COUNT(*) FROM complaints WHERE category_code = :code "
                            + "AND status IN (:active)",
                    new MapSqlParameterSource("code", code).addValue("active", HelpdeskStore.names(HelpdeskStatus.ACTIVE)),
                    Integer.class);
            if (open != null && open > 0) {
                throw conflict("This category still has open complaints. Finish them or change their category first");
            }
            db.update("DELETE FROM worker_trades WHERE category_code = :code", Map.of("code", code));
            db.update("UPDATE helpdesk_categories SET is_active = FALSE WHERE code = :code", Map.of("code", code));
            return old;
        });
        audit.record("CATEGORY_REMOVED", "CATEGORY", code, describe(removed));
    }

    /** Two admins changing the list at once wait for each other: names are only unique among the ones in use. */
    private static void lockList(NamedParameterJdbcTemplate db) {
        db.queryForList("SELECT code FROM helpdesk_categories WHERE code = 'OTHER' FOR UPDATE", Map.of());
    }

    private HelpdeskCategoryResponse active(NamedParameterJdbcTemplate db, String code) {
        return store.category(db, code)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Category not found"));
    }

    private static void requireFreeName(NamedParameterJdbcTemplate db, String name, String exceptCode) {
        Integer same = db.queryForObject("SELECT COUNT(*) FROM helpdesk_categories WHERE name = :name "
                        + "AND is_active = TRUE AND (:code IS NULL OR code <> :code)",
                new MapSqlParameterSource("name", name).addValue("code", exceptCode), Integer.class);
        if (same != null && same > 0) {
            throw conflict("A category with this name already exists");
        }
    }

    private static String clean(String name) {
        String text = name.strip().replaceAll(" {2,}", " ");
        if (text.codePoints().filter(Character::isLetter).count() < 2) {
            throw new IllegalArgumentException("Enter a name for the category");
        }
        return text;
    }

    private static String describe(HelpdeskCategoryResponse c) {
        return c.name() + ", " + c.slaHours() + " h";
    }

    private static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }
}
