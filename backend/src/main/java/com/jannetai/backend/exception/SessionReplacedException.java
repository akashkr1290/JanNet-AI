package com.jannetai.backend.exception;

/**
 * V41: this device was signed out because the account was opened on another
 * device. A kind of InvalidRefreshTokenException, so the same no-rollback rules
 * apply; GlobalExceptionHandler answers 401 SESSION_REPLACED, which the app
 * shows as its own screen instead of a plain "please sign in".
 */
public class SessionReplacedException extends InvalidRefreshTokenException {

    public static final String CODE = "SESSION_REPLACED";
    public static final String MESSAGE = "Your account was opened on another device, so this device was signed out";

    public SessionReplacedException() {
        super(MESSAGE);
    }
}
