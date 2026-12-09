package com.kjh.auth.recovery.application.port.out;

import com.kjh.auth.account.domain.Email;
import com.kjh.auth.account.domain.LoginId;
import java.util.UUID;
import java.util.Optional;

public interface PasswordResetCodeStore {
    // False requests another candidate when the previous code has the same digest.
    boolean reserve(Email email, String issuanceId, String digest);

    boolean activate(Email email, String issuanceId, String digest);

    void cancel(Email email, String issuanceId);

    void countVerificationRequest();

    // Consumes the code and saves its grant atomically. False covers all invalid codes.
    boolean verify(String codeDigest, String tokenDigest, Grant grant);

    void countResetRequest();

    Optional<Grant> findGrant(String tokenDigest);

    // Deletes the grant and outstanding codes before hashing or changing credentials.
    boolean consumeGrant(String tokenDigest, Grant grant);

    record Grant(UUID accountId, LoginId loginId, Email email) {
        @Override
        public String toString() {
            return "PasswordResetGrant[redacted]";
        }
    }
}
