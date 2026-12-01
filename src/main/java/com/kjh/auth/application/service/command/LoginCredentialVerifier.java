package com.kjh.auth.application.service.command;

import com.kjh.auth.application.port.out.LoginCredentialLookup;
import com.kjh.auth.application.port.out.LoginCredentialLookup.Credential;
import com.kjh.auth.application.port.out.LoginPasswordVerifier;
import com.kjh.auth.application.port.out.PasswordHashPort;
import com.kjh.auth.domain.model.CaregiverSignupFields;
import com.kjh.auth.domain.model.LoginId;

import java.util.Optional;
import java.util.UUID;

public final class LoginCredentialVerifier {
    private final LoginCredentialLookup credentials;
    private final LoginPasswordVerifier passwordVerifier;
    private final PasswordHashPort passwordHasher;

    public LoginCredentialVerifier(LoginCredentialLookup credentials, LoginPasswordVerifier passwordVerifier,
            PasswordHashPort passwordHasher) {
        this.credentials = credentials;
        this.passwordVerifier = passwordVerifier;
        this.passwordHasher = passwordHasher;
    }

    public Optional<VerifiedCredentials> verify(LoginId loginId, String password) {
        String normalizedPassword = CaregiverSignupFields.normalizePassword(password);
        Credential credential = credentials.findByLoginId(loginId).orElse(null);
        String storedHash = credential == null ? null : credential.passwordHash();
        boolean matched = passwordVerifier.matches(normalizedPassword, storedHash);
        if (!matched || storedHash == null || !credential.eligible()) {
            return Optional.empty();
        }

        String replacementHash = passwordVerifier.needsRehash(storedHash)
                ? passwordHasher.hash(normalizedPassword) : null;
        return Optional.of(new VerifiedCredentials(credential.accountId(), credential.accountUuid(),
                storedHash, replacementHash));
    }

    public record VerifiedCredentials(long accountId, UUID accountUuid, String verifiedPasswordHash,
                                      String replacementPasswordHash) {
        @Override
        public String toString() {
            return "VerifiedCredentials[rehashRequired=" + (replacementPasswordHash != null) + "]";
        }
    }
}
