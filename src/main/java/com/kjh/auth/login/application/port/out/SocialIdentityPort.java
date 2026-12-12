package com.kjh.auth.login.application.port.out;

import com.kjh.auth.login.domain.SocialProvider;

import java.util.Optional;

public interface SocialIdentityPort {
    /** Verifies the token with the provider, including that it was issued to this service; empty rejects it. */
    Optional<SocialIdentity> verify(SocialProvider provider, String accessToken);

    /** {@code verifiedEmail} is null when the provider did not share a verified email. */
    record SocialIdentity(SocialProvider provider, String providerId, String verifiedEmail) {
        @Override
        public String toString() {
            return "SocialIdentity[provider=" + provider + "]";
        }
    }

    final class UnavailableException extends RuntimeException {
        public UnavailableException(Throwable cause) {
            super(cause);
        }
    }
}
