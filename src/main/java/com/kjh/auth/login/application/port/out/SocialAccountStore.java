package com.kjh.auth.login.application.port.out;

import com.kjh.auth.account.domain.Email;
import com.kjh.auth.account.domain.Nickname;
import com.kjh.auth.login.application.port.out.SocialIdentityPort.SocialIdentity;

import java.util.Optional;
import java.util.UUID;
import java.util.function.BooleanSupplier;

public interface SocialAccountStore {
    /**
     * Returns the linked account. Without a link, creates the account, link and profile in one commit,
     * unless {@code email} is null or an account already uses it.
     */
    LinkedAccount resolve(SocialIdentity identity, Email email, String name, Nickname nickname);

    /** Creates the session under the account lock while the link is current and the account can log in. */
    Optional<Boolean> createSessionIfLinked(LinkedAccount account, SocialIdentity identity,
            BooleanSupplier createSession);

    record LinkedAccount(long id, UUID uuid, boolean created) {
    }

    final class EmailAlreadyRegisteredException extends RuntimeException {
    }

    /** No link exists and the provider shared no verified email, so the account cannot be created. */
    final class EmailRequiredException extends RuntimeException {
    }

    final class UnavailableException extends RuntimeException {
        public UnavailableException(Throwable cause) {
            super(cause);
        }
    }
}
