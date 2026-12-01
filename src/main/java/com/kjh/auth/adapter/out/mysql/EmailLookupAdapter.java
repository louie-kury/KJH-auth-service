package com.kjh.auth.adapter.out.mysql;

import com.kjh.auth.adapter.out.mysql.repository.AccountRepository;

import com.kjh.auth.application.exception.EmailVerificationException;
import com.kjh.auth.application.exception.EmailVerificationException.Error;
import com.kjh.auth.application.port.out.EmailLookupPort;
import com.kjh.auth.domain.model.Email;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;

public final class EmailLookupAdapter implements EmailLookupPort {
    private static final Logger LOGGER = LoggerFactory.getLogger(EmailLookupAdapter.class);
    private final AccountRepository accounts;

    public EmailLookupAdapter(AccountRepository accounts) {
        this.accounts = accounts;
    }

    @Override
    public boolean exists(Email email) {
        try {
            return accounts.existsByEmail(email.value());
        } catch (DataAccessException exception) {
            LOGGER.warn("Email lookup failed ({})", exception.getClass().getSimpleName());
            throw new EmailVerificationException(Error.SERVICE_UNAVAILABLE);
        }
    }
}
