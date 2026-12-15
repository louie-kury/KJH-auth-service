package com.kjh.auth.login.application.exception;

import com.kjh.auth.login.domain.SessionStatus;

public final class SessionInactiveException extends RuntimeException {
    private final SessionStatus reason;

    public SessionInactiveException(SessionStatus reason) {
        super(reason.name());
        this.reason = reason;
    }

    public SessionStatus reason() {
        return reason;
    }
}
