package com.kjh.auth.account.domain.exception;

public final class InvalidNicknameException extends IllegalArgumentException {
    public InvalidNicknameException() {
        super("Nickname must contain 2 to 10 Hangul syllables, ASCII letters, or digits");
    }
}
