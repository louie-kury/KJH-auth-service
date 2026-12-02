package com.kjh.auth.login.adapter.out.redis;

import com.kjh.auth.login.application.port.out.RefreshTokenStore;
import io.lettuce.core.ClientOptions;
import io.lettuce.core.RedisClient;
import io.lettuce.core.RedisCommandTimeoutException;
import io.lettuce.core.SetArgs;
import io.lettuce.core.api.StatefulRedisConnection;
import io.lettuce.core.api.sync.RedisCommands;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RedisRefreshTokenStoreTest {
    @Test
    @SuppressWarnings("unchecked")
    void reportsRedisCommandTimeoutAsUnavailable() {
        var redis = mock(RedisClient.class);
        StatefulRedisConnection<String, String> connection = mock(StatefulRedisConnection.class);
        RedisCommands<String, String> commands = mock(RedisCommands.class);
        when(redis.getOptions()).thenReturn(ClientOptions.builder().autoReconnect(false)
                .disconnectedBehavior(ClientOptions.DisconnectedBehavior.REJECT_COMMANDS).build());
        when(redis.connect()).thenReturn(connection);
        when(connection.sync()).thenReturn(commands);
        when(commands.set(anyString(), anyString(), any(SetArgs.class)))
                .thenThrow(new RedisCommandTimeoutException("Test Redis timeout"));

        assertThatExceptionOfType(RefreshTokenStore.UnavailableException.class).isThrownBy(
                () -> new RedisRefreshTokenStore(redis).save(UUID.randomUUID(), "a".repeat(64),
                        Instant.parse("2026-12-06T00:00:00Z")))
                .withCauseInstanceOf(RedisCommandTimeoutException.class);
        verify(commands).set(anyString(), anyString(), any(SetArgs.class));
        verify(connection).close();
    }
}
