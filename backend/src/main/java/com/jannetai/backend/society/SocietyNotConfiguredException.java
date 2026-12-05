package com.jannetai.backend.society;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/**
 * Society features are switched off because the provisioner account or the
 * credential secret is not set (see {@code app.society} in application.yml).
 * Answers HTTP 503 through GlobalExceptionHandler's ResponseStatusException
 * handler.
 */
public class SocietyNotConfiguredException extends ResponseStatusException {

    public SocietyNotConfiguredException() {
        super(HttpStatus.SERVICE_UNAVAILABLE,
                "Society features are not configured on this server (SOCIETY_PROVISIONER_USERNAME and "
                        + "SOCIETY_DB_CREDENTIAL_SECRET)");
    }
}
