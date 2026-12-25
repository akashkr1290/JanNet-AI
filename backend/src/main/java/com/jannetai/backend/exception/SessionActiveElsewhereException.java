package com.jannetai.backend.exception;

import java.time.LocalDateTime;

/**
 * V41: the password was right, but the account is signed in on another device
 * and the app asked to be told first (LoginRequest.takeOver = false). The app
 * shows the other device and signs in again with takeOver = true if the person
 * wants to continue here.
 */
public class SessionActiveElsewhereException extends RuntimeException {

    private final String deviceName;
    private final LocalDateTime lastUsedAt;

    public SessionActiveElsewhereException(String deviceName, LocalDateTime lastUsedAt) {
        super("Your account is open on another device");
        this.deviceName = deviceName;
        this.lastUsedAt = lastUsedAt;
    }

    public String getDeviceName() {
        return deviceName;
    }

    /** UTC; when that device last renewed its session. May be null. */
    public LocalDateTime getLastUsedAt() {
        return lastUsedAt;
    }
}
