package com.kjh.auth.recovery.application.exception;

public final class PasswordResetException extends RuntimeException {
    public enum Error { INVALID_RESET_CODE, INVALID_RESET_TOKEN, INVALID_PASSWORD, SERVICE_UNAVAILABLE }

    private final Error error;

    public PasswordResetException(Error error) {
        this(error, null);
    }

    public PasswordResetException(Error error, Throwable cause) {
        super(error.name(), cause);
        this.error = error;
    }

    public Error error() {
        return error;
    }
}
