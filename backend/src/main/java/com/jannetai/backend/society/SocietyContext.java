package com.jannetai.backend.society;

import com.jannetai.backend.society.entity.SocietyRole;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;
import java.util.Set;

/**
 * The society the current request is working in, set by
 * JwtAuthenticationFilter from a society access token (claim {@code sid})
 * after a live check that the society is ACTIVE and the person still holds an
 * APPROVED membership. Cleared at the end of every request.
 *
 * <p>The society is never taken from a URL, header or request body, so a
 * person can only ever reach the database of a society they belong to.
 */
public final class SocietyContext {

    /** The society for this request and the person's approved roles in it. */
    public record CurrentSociety(Long societyId, String publicId, String name, String dbName,
                                 Long userId, Set<SocietyRole> roles) {

        public CurrentSociety {
            SocietyNames.requireSocietyDbName(dbName);
            roles = Set.copyOf(roles);
        }

        public boolean hasRole(SocietyRole role) {
            return roles.contains(role);
        }

        public boolean hasAnyRole(SocietyRole... wanted) {
            for (SocietyRole role : wanted) {
                if (roles.contains(role)) {
                    return true;
                }
            }
            return false;
        }
    }

    private static final ThreadLocal<CurrentSociety> CURRENT = new ThreadLocal<>();

    private SocietyContext() {
    }

    public static Optional<CurrentSociety> current() {
        return Optional.ofNullable(CURRENT.get());
    }

    /** The current society, or HTTP 403 when the request was not made with a society token. */
    public static CurrentSociety require() {
        CurrentSociety society = CURRENT.get();
        if (society == null) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Enter a society first");
        }
        return society;
    }

    /** Only JwtAuthenticationFilter (and tests) may call this. */
    public static void set(CurrentSociety society) {
        CURRENT.set(society);
    }

    /** Only JwtAuthenticationFilter (and tests) may call this. */
    public static void clear() {
        CURRENT.remove();
    }
}
