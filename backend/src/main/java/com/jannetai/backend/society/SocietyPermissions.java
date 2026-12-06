package com.jannetai.backend.society;

import com.jannetai.backend.society.SocietyContext.CurrentSociety;
import com.jannetai.backend.society.entity.SocietyRole;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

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
}
