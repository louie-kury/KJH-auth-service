package com.kjh.auth.login.adapter.out.redis;

import com.kjh.auth.login.application.port.out.RefreshTokenStore;
import io.lettuce.core.RedisClient;
import io.lettuce.core.RedisException;
import io.lettuce.core.SetArgs;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Instant;
import java.util.UUID;
import java.util.regex.Pattern;

public final class RedisRefreshTokenStore implements RefreshTokenStore {
    private static final Logger LOGGER = LoggerFactory.getLogger(RedisRefreshTokenStore.class);
    private static final Pattern TOKEN_HASH = Pattern.compile("[0-9a-f]{64}");
    private final RedisClient redis;

    public RedisRefreshTokenStore(RedisClient redis) {
        if (redis.getOptions().isAutoReconnect()) {
            throw new IllegalArgumentException("Refresh token storage requires a Redis client with reconnect disabled");
        }
        this.redis = redis;
    }

    @Override
    public void save(UUID accountUuid, String tokenHash, Instant expiresAt) {
        if (!TOKEN_HASH.matcher(tokenHash).matches()) {
            throw new IllegalArgumentException("Refresh token hash must be a lowercase SHA-256 hex digest");
        }
        String key = "auth:login:refresh:" + tokenHash;
        try (var connection = redis.connect()) {
            String reply = connection.sync().set(key, accountUuid.toString(), SetArgs.Builder.nx().pxAt(expiresAt));
            if ("OK".equals(reply)) {
                return;
            }
            LOGGER.warn("Redis did not confirm creation of a refresh token record");
        } catch (RedisException exception) {
            LOGGER.warn("Refresh token storage failed ({})", exception.getClass().getSimpleName());
            throw new UnavailableException(exception);
        }
        throw new UnavailableException();
    }
}
