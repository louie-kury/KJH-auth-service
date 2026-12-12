package com.kjh.auth.account.application.exception;

public final class MyAccountException extends RuntimeException {
    public enum Error { AUTHENTICATION_REQUIRED, SERVICE_UNAVAILABLE }

    private final Error error;

    public MyAccountException(Error error) {
        this(error, null);
    }

    public MyAccountException(Error error, Throwable cause) {
        super(error.name(), cause);
        this.error = error;
    }

    public Error error() {
        return error;
    }
}
