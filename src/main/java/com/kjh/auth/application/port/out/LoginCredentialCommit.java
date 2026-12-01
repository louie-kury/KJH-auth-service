package com.kjh.auth.application.port.out;

import com.kjh.auth.application.service.command.LoginCredentialVerifier.VerifiedCredentials;

public interface LoginCredentialCommit {
    /** Commits any replacement hash if the verified credentials are still current. */
    boolean commit(VerifiedCredentials credentials);

    final class UnavailableException extends RuntimeException {
        public UnavailableException(Throwable cause) {
            super(cause);
        }
    }
}
