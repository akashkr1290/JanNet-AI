package com.jannetai.backend.society;

import com.jannetai.backend.society.SocietyContext.CurrentSociety;
import com.jannetai.backend.society.entity.SocietyRole;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.Collections;
import java.util.Set;

/** Role checks inside the current society (the roles come from SocietyContext, checked live per request). */
public final class SocietyPermissions {

    private SocietyPermissions() {
    }

    /** The current society if the person is its Society Admin; HTTP 403 otherwise. */
    public static CurrentSociety requireAdmin() {
        CurrentSociety society = SocietyContext.require();
        if (!society.hasRole(SocietyRole.SOCIETY_ADMIN)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only the Society Admin can do this");
        }
        return society;
    }

    /** The Society Admin or the Treasurer. */
    public static CurrentSociety requireMoney() {
        return require(SocietyRole.MONEY, "Only the Society Admin or the Treasurer can do this");
    }

    /** The Society Admin, the Treasurer or a committee member. */
    public static CurrentSociety requireTeam() {
        return require(SocietyRole.TEAM, "Only the Society Admin, the Treasurer or the committee can see this");
    }

    private static CurrentSociety require(Set<SocietyRole> roles, String message) {
        CurrentSociety society = SocietyContext.require();
        if (Collections.disjoint(society.roles(), roles)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, message);
        }
        return society;
    }
}
