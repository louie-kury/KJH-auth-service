package com.kjh.auth.recovery.adapter.out.redis;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.kjh.auth.account.domain.Email;
import com.kjh.auth.recovery.application.exception.LoginIdRecoveryException;
import com.kjh.auth.recovery.application.exception.LoginIdRecoveryException.Error;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;

class RedisRecoveryRequestLimiterTest {
    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    private final RedisRecoveryRequestLimiter limiter = new RedisRecoveryRequestLimiter(redis);

    @Test
    void globalRequestsUseRecoveryOnlyKeyAndLimit100() {
        when(redis.execute(any(), anyList(), any(Object[].class))).thenReturn(0L);
        limiter.countGlobalRequest();
        verify(redis).execute(any(), eq(List.of("auth:recovery:login-id:global")),
                anyString(), eq("100"));
    }

    @Test
    void normalizedEmailsShareHashedKeyOutsideSignupNamespace() {
        when(redis.execute(any(), anyList(), any(Object[].class))).thenReturn(0L);
        limiter.countEmailRequest(new Email(" Guardian@Example.com "));
        limiter.countEmailRequest(new Email("guardian@example.com"));
        verify(redis, times(2)).execute(any(),
                argThat(keys -> keys.size() == 1 && keys.get(0).matches("auth:recovery:login-id:email:[0-9a-f]{64}")),
                anyString());
    }

    @Test
    void positiveWaitBecomesRateLimit() {
        when(redis.execute(any(), anyList(), any(Object[].class))).thenReturn(47L);
        var error = assertThrows(LoginIdRecoveryException.class, limiter::countGlobalRequest);
        assertEquals(Error.RATE_LIMITED, error.error());
        assertEquals(47, error.retryAfterSeconds());
    }

    @Test
    void absentResultFailsClosed() {
        var error = assertThrows(LoginIdRecoveryException.class, limiter::countGlobalRequest);
        assertEquals(Error.SERVICE_UNAVAILABLE, error.error());
    }

    @Test
    void redisFailureFailsClosedAndKeepsCause() {
        var cause = new DataAccessResourceFailureException("test failure");
        when(redis.execute(any(), anyList(), any(Object[].class))).thenThrow(cause);
        var error = assertThrows(LoginIdRecoveryException.class, limiter::countGlobalRequest);
        assertEquals(Error.SERVICE_UNAVAILABLE, error.error());
        assertSame(cause, error.getCause());
    }
}
