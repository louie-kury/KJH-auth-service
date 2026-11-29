package com.kjh.auth.adapter.out.mysql;

import com.kjh.auth.application.exception.NicknameLookupUnavailableException;
import com.kjh.auth.application.port.out.NicknameLookupPort;
import com.kjh.auth.domain.model.Nickname;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;

public final class NicknameLookupAdapter implements NicknameLookupPort {
    private static final Logger LOGGER = LoggerFactory.getLogger(NicknameLookupAdapter.class);
    private final JdbcClient jdbc;

    public NicknameLookupAdapter(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public boolean exists(Nickname nickname) {
        try {
            return jdbc.sql("SELECT EXISTS (SELECT 1 FROM user_profile WHERE nickname = :nickname)")
                    .param("nickname", nickname.value())
                    .query(Boolean.class)
                    .single();
        } catch (DataAccessException exception) {
            LOGGER.warn("Nickname lookup failed ({})", exception.getClass().getSimpleName());
            throw new NicknameLookupUnavailableException();
        }
    }
}
