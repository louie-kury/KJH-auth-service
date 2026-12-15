package com.kjh.auth.login.domain;

public enum SessionStatus {
    ACTIVE,
    SESSION_REPLACED,
    SESSION_LOGGED_OUT,
    SESSION_EXPIRED,
    SESSION_COMPROMISED,
    SESSION_INVALID
}
