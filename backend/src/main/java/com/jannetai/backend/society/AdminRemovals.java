package com.jannetai.backend.society;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;

/**
 * "Remove this Society Admin" asked by one admin and waiting for a second one
 * (society migration V11). A question nobody answered is over after 7 days.
 */
@Component
public class AdminRemovals {

    static final int VALID_DAYS = 7;

    public record Asked(long byUserId, String byName) {
    }

    private final SocietyJdbc societyJdbc;

    public AdminRemovals(SocietyJdbc societyJdbc) {
        this.societyJdbc = societyJdbc;
    }

    /** Membership id to who asked, open questions only. */
    public Map<String, Asked> open() {
        Map<String, Asked> open = new HashMap<>();
        societyJdbc.current().query("SELECT membership_public_id, asked_by_user_id, asked_by_name FROM admin_removals "
                        + "WHERE asked_at > :since", new MapSqlParameterSource("since", LocalDateTime.now().minusDays(VALID_DAYS)),
                rs -> {
                    open.put(rs.getString("membership_public_id"),
                            new Asked(rs.getLong("asked_by_user_id"), rs.getString("asked_by_name")));
                });
        return open;
    }

    public void ask(String membershipId, long userId, String name) {
        societyJdbc.current().update("REPLACE INTO admin_removals (membership_public_id, asked_by_user_id, asked_by_name, "
                        + "asked_at) VALUES (:id, :by, :name, :now)",
                new MapSqlParameterSource("id", membershipId).addValue("by", userId).addValue("name", name)
                        .addValue("now", LocalDateTime.now()));
    }

    public void forget(String membershipId) {
        societyJdbc.current().update("DELETE FROM admin_removals WHERE membership_public_id = :id",
                new MapSqlParameterSource("id", membershipId));
    }
}
