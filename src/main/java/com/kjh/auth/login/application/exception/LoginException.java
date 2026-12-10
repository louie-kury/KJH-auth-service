package com.kjh.auth.login.application.exception;

public final class LoginException extends RuntimeException {
    public enum Error {
        INVALID_CREDENTIALS,
        SERVICE_UNAVAILABLE
    }

    private final Error error;

    public LoginException(Error error) {
        this(error, null);
    }

    public LoginException(Error error, Throwable cause) {
        super(error.name(), cause);
        this.error = error;
    }

    public Error error() {
        return error;
    }
}
