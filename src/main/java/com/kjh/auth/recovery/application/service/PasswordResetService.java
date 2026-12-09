package com.kjh.auth.recovery.application.service;

import com.kjh.auth.account.domain.Email;
import com.kjh.auth.account.domain.LoginId;
import com.kjh.auth.recovery.application.exception.PasswordResetException;
import com.kjh.auth.recovery.application.exception.PasswordResetException.Error;
import com.kjh.auth.recovery.application.port.in.PasswordResetUseCase;
import com.kjh.auth.recovery.application.port.out.PasswordResetAccountLookup;
import com.kjh.auth.recovery.application.port.out.PasswordResetCodeStore;
import com.kjh.auth.recovery.application.port.out.PasswordResetEmailSender;
import com.kjh.auth.recovery.application.port.out.RecoveryRequestLimiter;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class PasswordResetService implements PasswordResetUseCase {
    private static final Logger LOGGER = LoggerFactory.getLogger(PasswordResetService.class);
    private final PasswordResetAccountLookup accounts;
    private final PasswordResetCodeStore codes;
    private final PasswordResetEmailSender sender;
    private final RecoveryRequestLimiter limiter;
    private final PasswordResetSecrets secrets;

    public PasswordResetService(PasswordResetAccountLookup accounts, PasswordResetCodeStore codes,
            PasswordResetEmailSender sender, RecoveryRequestLimiter limiter, PasswordResetSecrets secrets) {
        this.accounts = accounts;
        this.codes = codes;
        this.sender = sender;
        this.limiter = limiter;
        this.secrets = secrets;
    }

    @Override
    public void countSendRequest() {
        limiter.countGlobalRequest();
    }

    @Override
    public void sendCode(LoginId loginId, Email email) {
        limiter.countEmailRequest(email);
        accounts.find(loginId, email).ifPresent(accountId -> send(accountId, loginId, email));
    }

    private void send(UUID accountId, LoginId loginId, Email email) {
        String issuanceId = UUID.randomUUID().toString();
        try {
            String code;
            String digest;
            do {
                code = secrets.newCode();
                digest = secrets.codeDigest(accountId, loginId, email, code);
            } while (!codes.reserve(email, issuanceId, digest));
            sender.send(email, code);
            if (!codes.activate(email, issuanceId, digest)) {
                throw new PasswordResetException(Error.SERVICE_UNAVAILABLE);
            }
        } catch (PasswordResetException exception) {
            // Delivery/storage failures must not reveal whether the account matched.
            LOGGER.warn("Password reset code delivery failed ({})", exception.error());
            try {
                codes.cancel(email, issuanceId);
            } catch (PasswordResetException cleanupFailure) {
                LOGGER.warn("Password reset reservation cleanup failed; Redis TTL will release it");
            }
        }
    }
}
