package com.kjh.auth.recovery.application.service;

import com.kjh.auth.account.domain.Email;
import com.kjh.auth.recovery.application.exception.LoginIdRecoveryException;
import com.kjh.auth.recovery.application.port.in.LoginIdRecoveryUseCase;
import com.kjh.auth.recovery.application.port.out.LoginIdEmailSender;
import com.kjh.auth.recovery.application.port.out.RecoveryAccountLookup;
import com.kjh.auth.recovery.application.port.out.RecoveryRequestLimiter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class LoginIdRecoveryService implements LoginIdRecoveryUseCase {
    private static final Logger LOGGER = LoggerFactory.getLogger(LoginIdRecoveryService.class);
    private final RecoveryAccountLookup accounts;
    private final LoginIdEmailSender sender;
    private final RecoveryRequestLimiter limiter;

    public LoginIdRecoveryService(RecoveryAccountLookup accounts, LoginIdEmailSender sender,
            RecoveryRequestLimiter limiter) {
        this.accounts = accounts;
        this.sender = sender;
        this.limiter = limiter;
    }

    @Override
    public void countRequest() {
        limiter.countGlobalRequest();
    }

    @Override
    public void recover(Email email) {
        limiter.countEmailRequest(email);
        accounts.findLoginId(email).ifPresent(loginId -> {
            try {
                sender.send(email, loginId);
            } catch (LoginIdRecoveryException exception) {
                // Keep the same acceptance response when delivery fails to avoid exposing account existence.
                LOGGER.warn("Login ID recovery email delivery failed ({})", exception.error());
            }
        });
    }
}
