package com.kjh.auth.login.adapter.out.redis;

import com.kjh.auth.login.application.port.out.RefreshTokenStore;
import com.kjh.auth.login.application.service.RefreshTokenGenerator;
import io.lettuce.core.ClientOptions;
import io.lettuce.core.RedisClient;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

@EnabledIfEnvironmentVariable(named = "AUTH001_TEST_REDIS_PORT", matches = "[0-9]+")
class RedisRefreshTokenStoreIntegrationTests {
    private static final RedisScript<Long> EXPIRY_MILLIS = RedisScript.of(
            "return redis.call('PEXPIRETIME', KEYS[1])", Long.class);

    @Test
    void storesOnlyTheHashAndAccountWithTheOriginalAbsoluteExpiryAndRejectsCollisions() {
        int port = Integer.parseInt(System.getenv("AUTH001_TEST_REDIS_PORT"));
        var connectionFactory = new LettuceConnectionFactory("127.0.0.1", port);
        connectionFactory.afterPropertiesSet();
        var redis = new StringRedisTemplate(connectionFactory);
        var writer = RedisClient.create("redis://127.0.0.1:" + port);
        writer.setOptions(ClientOptions.builder().autoReconnect(false)
                .disconnectedBehavior(ClientOptions.DisconnectedBehavior.REJECT_COMMANDS).build());
        var store = new RedisRefreshTokenStore(writer);
        Instant issuedAt = Instant.now().minusSeconds(10);
        var token = new RefreshTokenGenerator(Clock.fixed(issuedAt, ZoneOffset.UTC)).generate();
        String key = "auth:login:refresh:" + token.hash();
        UUID account = UUID.randomUUID();

        try {
            store.save(account, token.hash(), token.expiresAt());

            assertThat(redis.opsForValue().get(key)).isEqualTo(account.toString());
            assertThat(redis.hasKey("auth:login:refresh:" + token.value())).isFalse();
            assertThat(redis.execute(EXPIRY_MILLIS, List.of(key))).isEqualTo(token.expiresAt().toEpochMilli());

            assertThatExceptionOfType(RefreshTokenStore.UnavailableException.class).isThrownBy(
                    () -> store.save(UUID.randomUUID(), token.hash(), token.expiresAt().plusSeconds(30)));

            assertThat(redis.opsForValue().get(key)).isEqualTo(account.toString());
            assertThat(redis.execute(EXPIRY_MILLIS, List.of(key))).isEqualTo(token.expiresAt().toEpochMilli());
        } finally {
            try {
                redis.delete(key);
            } finally {
                try {
                    writer.shutdown();
                } finally {
                    connectionFactory.destroy();
                }
            }
        }
    }
}
