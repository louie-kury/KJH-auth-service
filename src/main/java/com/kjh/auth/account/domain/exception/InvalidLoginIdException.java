package com.kjh.auth.account.domain.exception;

public final class InvalidLoginIdException extends IllegalArgumentException {
    public InvalidLoginIdException() {
        super("Login ID must contain 4 to 20 ASCII letters or digits");
    }
}
