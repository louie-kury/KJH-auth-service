package com.kjh.auth.withdrawal.application.exception;

public final class WithdrawalException extends RuntimeException {
    public enum Error { AUTHENTICATION_REQUIRED, INVALID_PASSWORD, REAUTHENTICATION_REQUIRED, SERVICE_UNAVAILABLE }

    private final Error error;

    public WithdrawalException(Error error) {
        this(error, null);
    }

    public WithdrawalException(Error error, Throwable cause) {
        super(error.name(), cause);
        this.error = error;
    }

    public Error error() {
        return error;
    }
}
