package com.kjh.auth.adapter.out.mysql;

import com.kjh.auth.application.exception.LoginIdLookupUnavailableException;
import com.kjh.auth.application.port.out.LoginIdLookupPort;
import com.kjh.auth.domain.model.LoginId;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;

public final class LoginIdLookupAdapter implements LoginIdLookupPort {
    private static final Logger LOGGER = LoggerFactory.getLogger(LoginIdLookupAdapter.class);
    private final JdbcClient jdbc;

    public LoginIdLookupAdapter(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public boolean exists(LoginId loginId) {
        try {
            return jdbc.sql("SELECT EXISTS (SELECT 1 FROM login_credential WHERE login_id = :loginId)")
                    .param("loginId", loginId.value())
                    .query(Boolean.class)
                    .single();
        } catch (DataAccessException exception) {
            LOGGER.warn("Login ID lookup failed ({})", exception.getClass().getSimpleName());
            throw new LoginIdLookupUnavailableException();
        }
    }
}
