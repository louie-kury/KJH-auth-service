package com.kjh.auth.domain.exception;

public final class InvalidBirthDateException extends IllegalArgumentException {
    public InvalidBirthDateException() {
        super("Invalid caregiver birth date");
    }
}
