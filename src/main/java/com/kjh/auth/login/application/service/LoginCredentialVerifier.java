package com.kjh.auth.login.application.service;

import com.kjh.auth.account.domain.PasswordNormalization;
import com.kjh.auth.login.application.port.out.CompletePendingProfilePort;
import com.kjh.auth.login.application.port.out.LoginCredentialLookup;
import com.kjh.auth.login.application.port.out.LoginCredentialLookup.Credential;
import com.kjh.auth.login.application.port.out.LoginPasswordVerifier;
import com.kjh.auth.common.application.port.out.PasswordHashPort;
import com.kjh.auth.account.domain.LoginId;

import java.util.Optional;
import java.util.UUID;

public final class LoginCredentialVerifier {
    private final LoginCredentialLookup credentials;
    private final LoginPasswordVerifier passwordVerifier;
    private final PasswordHashPort passwordHasher;
    private final CompletePendingProfilePort pendingProfiles;

    public LoginCredentialVerifier(LoginCredentialLookup credentials, LoginPasswordVerifier passwordVerifier,
            PasswordHashPort passwordHasher, CompletePendingProfilePort pendingProfiles) {
        this.credentials = credentials;
        this.passwordVerifier = passwordVerifier;
        this.passwordHasher = passwordHasher;
        this.pendingProfiles = pendingProfiles;
    }

    public Optional<VerifiedCredentials> verify(LoginId loginId, String password) {
        String normalizedPassword = PasswordNormalization.normalize(password);
        Credential credential = credentials.findByLoginId(loginId).orElse(null);
        String storedHash = credential == null ? null : credential.passwordHash();
        boolean matched = passwordVerifier.matches(normalizedPassword, storedHash);
        if (!matched || storedHash == null) {
            return Optional.empty();
        }
        if (!credential.eligible()
                && !pendingProfiles.completeIfPresent(credential.accountId(), credential.accountUuid())) {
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
