package com.kjh.auth.adapter.out.mysql;

import com.kjh.auth.adapter.out.mysql.repository.UserProfileRepository;

import com.kjh.auth.application.exception.NicknameLookupUnavailableException;
import com.kjh.auth.application.port.out.NicknameLookupPort;
import com.kjh.auth.domain.model.Nickname;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;

public final class NicknameLookupAdapter implements NicknameLookupPort {
    private static final Logger LOGGER = LoggerFactory.getLogger(NicknameLookupAdapter.class);
    private final UserProfileRepository profiles;

    public NicknameLookupAdapter(UserProfileRepository profiles) {
        this.profiles = profiles;
    }

    @Override
    public boolean exists(Nickname nickname) {
        try {
            return profiles.existsByNickname(nickname.value());
        } catch (DataAccessException exception) {
            LOGGER.warn("Nickname lookup failed ({})", exception.getClass().getSimpleName());
            throw new NicknameLookupUnavailableException();
        }
    }
}
