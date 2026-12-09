package com.kjh.auth.recovery.application.exception;

public final class LoginIdRecoveryException extends RuntimeException {
    public enum Error { RATE_LIMITED, SERVICE_UNAVAILABLE }

    private final Error error;
    private final long retryAfterSeconds;

    public LoginIdRecoveryException(Error error, long retryAfterSeconds) {
        this(error, retryAfterSeconds, null);
    }

    public LoginIdRecoveryException(Error error, long retryAfterSeconds, Throwable cause) {
        super(error.name(), cause);
        this.error = error;
        this.retryAfterSeconds = retryAfterSeconds;
    }

    public Error error() { return error; }
    public long retryAfterSeconds() { return retryAfterSeconds; }
}
