package com.kjh.auth.login.adapter.out.redis;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;

import static org.assertj.core.api.Assertions.assertThat;

@EnabledIfEnvironmentVariable(named = "AUTH001_TEST_REDIS_PORT", matches = "[0-9]+")
class RedisLoginRateLimiterIntegrationTests {
    @Test
    void permitsThreeConcurrentRequestsPerIpAndIgnoresExpiredAttempts() throws Exception {
        int port = Integer.parseInt(System.getenv("AUTH001_TEST_REDIS_PORT"));
        LettuceConnectionFactory connectionFactory = new LettuceConnectionFactory("127.0.0.1", port);
        connectionFactory.afterPropertiesSet();
        var executor = Executors.newFixedThreadPool(4);
        try {
            StringRedisTemplate redis = new StringRedisTemplate(connectionFactory);
            RedisLoginRateLimiter limiter = new RedisLoginRateLimiter(redis);
            String ip = testIp();
            Callable<Long> attempt = () -> limiter.retryAfterSeconds(ip);
            var results = executor.invokeAll(List.of(attempt, attempt, attempt, attempt));

            assertThat(List.of(results.get(0).get(), results.get(1).get(), results.get(2).get(), results.get(3).get()))
                    .filteredOn(wait -> wait == 0).hasSize(3);
            assertThat(limiter.retryAfterSeconds(ip)).isBetween(1L, 10L);
            assertThat(limiter.retryAfterSeconds(testIp())).isZero();

            String key = "auth:login:ip:" + ip;
            String oldestAttempt = redis.opsForZSet().range(key, 0, 0).iterator().next();
            double expiredScore = redis.opsForZSet().score(key, oldestAttempt) - 10_001;
            redis.opsForZSet().add(key, oldestAttempt, expiredScore);
            assertThat(limiter.retryAfterSeconds(ip)).isZero();
            assertThat(limiter.retryAfterSeconds(ip)).isBetween(1L, 10L);
        } finally {
            executor.shutdownNow();
            connectionFactory.destroy();
        }
    }

    private static String testIp() {
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 16);
        return "2001:db8::" + suffix.substring(0, 4) + ":" + suffix.substring(4, 8)
                + ":" + suffix.substring(8, 12) + ":" + suffix.substring(12, 16);
    }
}
