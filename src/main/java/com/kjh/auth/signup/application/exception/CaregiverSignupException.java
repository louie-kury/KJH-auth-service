package com.kjh.auth.signup.application.exception;

public final class CaregiverSignupException extends RuntimeException {
    private final Error error;

    public CaregiverSignupException(Error error) {
        super(error.name());
        this.error = error;
    }

    public Error error() {
        return error;
    }

    public enum Error {
        EMAIL_VERIFICATION_PROOF_INVALID,
        EMAIL_VERIFICATION_EMAIL_MISMATCH,
        LOGIN_ID_ALREADY_EXISTS,
        NICKNAME_ALREADY_EXISTS,
        EMAIL_ALREADY_EXISTS,
        SERVICE_UNAVAILABLE
    }
}
