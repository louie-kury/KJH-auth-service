package com.kjh.auth.login.application.port.out;

import com.kjh.auth.account.domain.LoginId;

import java.util.Optional;
import java.util.UUID;

public interface LoginCredentialLookup {
    Optional<Credential> findByLoginId(LoginId loginId);

    record Credential(long accountId, UUID accountUuid, String passwordHash, boolean eligible) {
        @Override
        public String toString() {
            return "Credential[eligible=" + eligible + "]";
        }
    }

    final class UnavailableException extends RuntimeException {
        public UnavailableException(Throwable cause) {
            super(cause);
        }
    }
}
