package com.jannetai.backend.society.audit;

import com.jannetai.backend.repository.UserRepository;
import com.jannetai.backend.society.SocietyContext;
import com.jannetai.backend.society.SocietyContext.CurrentSociety;
import com.jannetai.backend.society.SocietyJdbc;
import com.jannetai.backend.society.entity.SocietyRole;
import com.jannetai.backend.entity.User;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Writes one row to the society's audit log (society migration V5) for a
 * sensitive action done in the current request. A failure to write is
 * logged and does not undo the action: the action already happened and the
 * person must see its result.
 */
@Component
public class SocietyAudit {

    private static final Logger log = LoggerFactory.getLogger(SocietyAudit.class);
    private static final List<SocietyRole> ROLE_ORDER = List.of(SocietyRole.SOCIETY_ADMIN, SocietyRole.TREASURER,
            SocietyRole.COMMITTEE, SocietyRole.GUARD,
            SocietyRole.MAINTENANCE, SocietyRole.WORKER, SocietyRole.OWNER, SocietyRole.CO_OWNER, SocietyRole.TENANT, SocietyRole.FAMILY);

    private final SocietyJdbc societyJdbc;
    private final UserRepository userRepository;

    public SocietyAudit(SocietyJdbc societyJdbc, UserRepository userRepository) {
        this.societyJdbc = societyJdbc;
        this.userRepository = userRepository;
    }

    /**
     * @param action     what was done, e.g. BLOCK_ADDED, POST_HIDDEN, GEOFENCE_CHANGED
     * @param targetType what it was done to, e.g. BLOCK, POST, SOCIETY, STAFF, DAILY_HELP
     * @param targetId   the public id of the target, or null
     * @param detail     a short human-readable detail (at most 300 characters), or null
     */
    public void record(String action, String targetType, String targetId, String detail) {
        CurrentSociety society = SocietyContext.require();
        try {
            String name = userRepository.findById(society.userId()).map(User::getFullName)
                    .filter(n -> n != null && !n.isBlank()).orElse("Member");
            String role = ROLE_ORDER.stream().filter(society::hasRole).findFirst().map(Enum::name).orElse("MEMBER");
            societyJdbc.current().update("INSERT INTO society_audit_log (actor_user_id, actor_name, actor_role, action, "
                            + "target_type, target_id, detail, created_at) VALUES (:actor, :name, :role, :action, :type, "
                            + ":target, :detail, :now)",
                    new MapSqlParameterSource("actor", society.userId())
                            .addValue("name", cut(name, 120))
                            .addValue("role", role)
                            .addValue("action", cut(action, 40))
                            .addValue("type", cut(targetType, 24))
                            .addValue("target", cut(targetId, 36))
                            .addValue("detail", cut(detail, 300))
                            .addValue("now", LocalDateTime.now()));
        } catch (RuntimeException ex) {
            log.error("Society {} audit write failed for {} on {} {}", society.publicId(), action, targetType, targetId, ex);
        }
    }

    static String cut(String text, int max) {
        return text == null || text.length() <= max ? text : text.substring(0, max);
    }
}
