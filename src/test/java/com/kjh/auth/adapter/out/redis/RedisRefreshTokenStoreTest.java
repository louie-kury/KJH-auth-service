package com.kjh.auth.adapter.out.redis;

import com.kjh.auth.application.port.out.RefreshTokenStore;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RedisRefreshTokenStoreTest {
    @Test
    void reportsRedisCommandTimeoutAsUnavailable() {
        var redis = mock(StringRedisTemplate.class);
        when(redis.execute(ArgumentMatchers.<RedisCallback<Boolean>>any()))
                .thenThrow(new QueryTimeoutException("Test Redis timeout"));

        assertThatExceptionOfType(RefreshTokenStore.UnavailableException.class).isThrownBy(
                () -> new RedisRefreshTokenStore(redis).save(UUID.randomUUID(), "a".repeat(64),
                        Instant.parse("2026-12-06T00:00:00Z")));
    }
}
