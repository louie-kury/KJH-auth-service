package com.kjh.auth.application.port.out;

public interface LoginPasswordVerifier {
    /** A missing hash still requires verification work and must never match. */
    boolean matches(String normalizedPassword, String storedHash);

    boolean needsRehash(String storedHash);
}
