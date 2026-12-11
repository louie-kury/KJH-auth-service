package com.kjh.auth.login.application.service;

import com.kjh.auth.account.domain.Email;
import com.kjh.auth.account.domain.Nickname;
import com.kjh.auth.login.application.exception.LoginException;
import com.kjh.auth.login.application.exception.LoginException.Error;
import com.kjh.auth.login.application.port.in.SocialLoginUseCase;
import com.kjh.auth.login.application.port.in.dto.LoginResult;
import com.kjh.auth.login.application.port.in.dto.SocialLoginCommand;
import com.kjh.auth.login.application.port.out.AccessTokenIssuer;
import com.kjh.auth.login.application.port.out.SessionStorePort;
import com.kjh.auth.login.application.port.out.SocialAccountStore;
import com.kjh.auth.login.application.port.out.SocialAccountStore.LinkedAccount;
import com.kjh.auth.login.application.port.out.SocialIdentityPort;
import com.kjh.auth.login.application.port.out.SocialIdentityPort.SocialIdentity;
import com.kjh.auth.login.application.service.RefreshTokenGenerator.IssuedToken;
import com.kjh.auth.signup.application.exception.CaregiverSignupException;
import com.kjh.auth.signup.application.service.MemberProfileSetupService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.UUID;

public final class SocialLoginService implements SocialLoginUseCase {
    private static final Logger LOGGER = LoggerFactory.getLogger(SocialLoginService.class);
    private static final int MAX_NAME_LENGTH = 100;

    private final SocialIdentityPort identities;
    private final SocialAccountStore accounts;
    private final MemberProfileSetupService profiles;
    private final AccessTokenIssuer accessTokens;
    private final SessionStorePort sessions;
    private final RefreshTokenGenerator refreshTokens;

    public SocialLoginService(SocialIdentityPort identities, SocialAccountStore accounts,
            MemberProfileSetupService profiles, AccessTokenIssuer accessTokens, SessionStorePort sessions,
            RefreshTokenGenerator refreshTokens) {
        this.identities = identities;
        this.accounts = accounts;
        this.profiles = profiles;
        this.accessTokens = accessTokens;
        this.sessions = sessions;
        this.refreshTokens = refreshTokens;
    }

    @Override
    public LoginResult authenticate(SocialLoginCommand command) {
        try {
            SocialIdentity identity = identities.verify(command.provider(), command.providerAccessToken())
                    .filter(verified -> command.providerAccountId() == null
                            || command.providerAccountId().equals(verified.providerId()))
                    .orElseThrow(() -> new LoginException(Error.SOCIAL_AUTHENTICATION_FAILED));
            Email email = verifiedEmail(identity);
            Nickname nickname = Nickname.random();
            LinkedAccount account = accounts.resolve(identity, email, displayName(command.name(), nickname), nickname);
            if (account.created()) {
                startProfileSetup(account.uuid());
            }
            UUID sessionId = UUID.randomUUID();
            var accessToken = accessTokens.issue(account.uuid(), sessionId);
            IssuedToken refreshToken = refreshTokens.generate();
            boolean replaced = createSession(account, identity, sessionId, refreshToken);
            return new LoginResult(accessToken.value(), refreshToken.value(), sessionId, accessToken.expiresAt(),
                    refreshToken.expiresAt(), replaced);
        } catch (SocialAccountStore.EmailAlreadyRegisteredException exception) {
            throw new LoginException(Error.SOCIAL_EMAIL_ALREADY_REGISTERED, exception);
        } catch (SocialAccountStore.EmailRequiredException exception) {
            throw new LoginException(Error.SOCIAL_EMAIL_REQUIRED, exception);
        } catch (SocialIdentityPort.UnavailableException | SocialAccountStore.UnavailableException
                | AccessTokenIssuer.UnavailableException | SessionStorePort.UnavailableException exception) {
            throw new LoginException(Error.SERVICE_UNAVAILABLE, exception);
        }
    }

    // Null is only rejected for new signups; existing links log in even after email consent is withdrawn.
    private static Email verifiedEmail(SocialIdentity identity) {
        if (identity.verifiedEmail() == null) {
            return null;
        }
        try {
            return new Email(identity.verifiedEmail());
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }

    // The BFF name is display-only; fall back to the nickname rather than reject the login.
    private static String displayName(String name, Nickname nickname) {
        String stripped = name == null ? "" : name.strip();
        boolean usable = !stripped.isEmpty() && stripped.length() <= MAX_NAME_LENGTH
                && stripped.codePoints().noneMatch(Character::isISOControl);
        return usable ? stripped : nickname.value();
    }

    // The committed account stays pending on failure, and the retry sweep completes the Member profile.
    private void startProfileSetup(UUID accountUuid) {
        try {
            profiles.retry(accountUuid.toString());
        } catch (CaregiverSignupException exception) {
            LOGGER.warn("Social Member profile setup deferred ({})", exception.error());
        }
    }

    private boolean createSession(LinkedAccount account, SocialIdentity identity, UUID sessionId,
            IssuedToken token) {
        try {
            return accounts.createSessionIfLinked(account, identity,
                            () -> sessions.create(account.uuid(), sessionId, token.hash(), token.expiresAt()))
                    .orElseThrow(() -> new LoginException(Error.SOCIAL_AUTHENTICATION_FAILED));
        } catch (SocialAccountStore.UnavailableException | SessionStorePort.UnavailableException exception) {
            // The Redis write may have landed before the MySQL commit failed.
            try {
                sessions.logout(token.hash());
            } catch (SessionStorePort.UnavailableException cleanupFailure) {
                exception.addSuppressed(cleanupFailure);
            }
            throw exception;
        }
    }
}
