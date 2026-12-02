package com.kjh.auth.login.adapter.out.redis;

import com.kjh.auth.login.application.port.out.LoginRateLimiter;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RedisLoginRateLimiterTest {
    @Test
    void reportsRedisFailureAsUnavailable() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        when(redis.execute(ArgumentMatchers.<RedisScript<Long>>any(), anyList(), anyString()))
                .thenThrow(new DataAccessResourceFailureException("Test Redis outage"));

        assertThatThrownBy(() -> new RedisLoginRateLimiter(redis).retryAfterSeconds("192.0.2.1"))
                .isInstanceOf(LoginRateLimiter.UnavailableException.class);
    }
}
