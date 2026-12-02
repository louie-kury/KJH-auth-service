package com.kjh.auth.login.application.exception;

public final class LoginException extends RuntimeException {
    public enum Error {
        INVALID_CREDENTIALS,
        RATE_LIMITED,
        SERVICE_UNAVAILABLE
    }

    private final Error error;
    private final long retryAfterSeconds;

    public LoginException(Error error) {
        this(error, 0, null);
    }

    public LoginException(Error error, Throwable cause) {
        this(error, 0, cause);
    }

    public LoginException(long retryAfterSeconds) {
        this(Error.RATE_LIMITED, retryAfterSeconds, null);
    }

    private LoginException(Error error, long retryAfterSeconds, Throwable cause) {
        super(error.name(), cause);
        this.error = error;
        this.retryAfterSeconds = retryAfterSeconds;
    }

    public Error error() {
        return error;
    }

    public long retryAfterSeconds() {
        return retryAfterSeconds;
    }
}
