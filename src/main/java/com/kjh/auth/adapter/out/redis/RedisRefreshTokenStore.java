package com.kjh.auth.adapter.out.redis;

import com.kjh.auth.application.port.out.RefreshTokenStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.connection.SetCondition;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.types.Expiration;

import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

import static java.nio.charset.StandardCharsets.US_ASCII;

public final class RedisRefreshTokenStore implements RefreshTokenStore {
    private static final Logger LOGGER = LoggerFactory.getLogger(RedisRefreshTokenStore.class);
    private static final Pattern TOKEN_HASH = Pattern.compile("[0-9a-f]{64}");
    private final StringRedisTemplate redis;

    public RedisRefreshTokenStore(StringRedisTemplate redis) {
        this.redis = redis;
    }

    @Override
    public void save(UUID accountUuid, String tokenHash, Instant expiresAt) {
        if (!TOKEN_HASH.matcher(tokenHash).matches()) {
            throw new IllegalArgumentException("Refresh token hash must be a lowercase SHA-256 hex digest");
        }
        byte[] key = ("auth:login:refresh:" + tokenHash).getBytes(US_ASCII);
        byte[] value = accountUuid.toString().getBytes(US_ASCII);
        Expiration expiration = Expiration.unixTimestamp(expiresAt.toEpochMilli(), TimeUnit.MILLISECONDS);
        try {
            Boolean stored = redis.execute((RedisCallback<Boolean>) connection ->
                    connection.stringCommands().set(key, value, SetCondition.ifAbsent(), expiration));
            if (Boolean.TRUE.equals(stored)) {
                return;
            }
            LOGGER.warn("Redis did not confirm creation of a refresh token record");
        } catch (DataAccessException exception) {
            LOGGER.warn("Refresh token storage failed ({})", exception.getClass().getSimpleName());
            throw new UnavailableException(exception);
        }
        throw new UnavailableException();
    }
}
