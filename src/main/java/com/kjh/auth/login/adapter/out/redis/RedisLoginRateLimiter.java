package com.kjh.auth.login.adapter.out.redis;

import com.kjh.auth.login.application.port.out.LoginRateLimiter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;

import java.util.List;
import java.util.UUID;

public final class RedisLoginRateLimiter implements LoginRateLimiter {
    private static final Logger LOGGER = LoggerFactory.getLogger(RedisLoginRateLimiter.class);
    private static final RedisScript<Long> COUNT_REQUEST = RedisScript.of(
            new ClassPathResource("redis/count-login-request.lua"), Long.class);

    private final StringRedisTemplate redis;

    public RedisLoginRateLimiter(StringRedisTemplate redis) {
        this.redis = redis;
    }

    @Override
    public long retryAfterSeconds(String clientIp) {
        try {
            Long wait = redis.execute(COUNT_REQUEST, List.of("auth:login:ip:" + clientIp), UUID.randomUUID().toString());
            if (wait != null && wait >= 0 && wait <= 10) {
                return wait;
            }
            LOGGER.warn("Login rate limiter received an invalid Redis result");
        } catch (DataAccessException exception) {
            LOGGER.warn("Login rate limiter Redis operation failed ({})", exception.getClass().getSimpleName());
            throw new UnavailableException(exception);
        }
        throw new UnavailableException();
    }
}
