package com.kjh.auth.adapter.out.mysql;

import com.kjh.auth.adapter.out.mysql.repository.LoginCredentialRepository;

import com.kjh.auth.application.exception.LoginIdLookupUnavailableException;
import com.kjh.auth.application.port.out.LoginIdLookupPort;
import com.kjh.auth.domain.model.LoginId;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;

public final class LoginIdLookupAdapter implements LoginIdLookupPort {
    private static final Logger LOGGER = LoggerFactory.getLogger(LoginIdLookupAdapter.class);
    private final LoginCredentialRepository credentials;

    public LoginIdLookupAdapter(LoginCredentialRepository credentials) {
        this.credentials = credentials;
    }

    @Override
    public boolean exists(LoginId loginId) {
        try {
            return credentials.existsByLoginId(loginId.value());
        } catch (DataAccessException exception) {
            LOGGER.warn("Login ID lookup failed ({})", exception.getClass().getSimpleName());
            throw new LoginIdLookupUnavailableException();
        }
    }
}
