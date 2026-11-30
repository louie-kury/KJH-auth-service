package com.kjh.auth.adapter.out.mysql;

import com.kjh.auth.application.exception.EmailVerificationException;
import com.kjh.auth.application.exception.EmailVerificationException.Error;
import com.kjh.auth.application.port.out.EmailLookupPort;
import com.kjh.auth.domain.model.Email;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;

public final class EmailLookupAdapter implements EmailLookupPort {
    private static final Logger LOGGER = LoggerFactory.getLogger(EmailLookupAdapter.class);
    private final JdbcClient jdbc;

    public EmailLookupAdapter(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public boolean exists(Email email) {
        try {
            return jdbc.sql("SELECT EXISTS (SELECT 1 FROM account WHERE email = :email)")
                    .param("email", email.value())
                    .query(Boolean.class)
                    .single();
        } catch (DataAccessException exception) {
            LOGGER.warn("Email lookup failed ({})", exception.getClass().getSimpleName());
            throw new EmailVerificationException(Error.SERVICE_UNAVAILABLE);
        }
    }
}
