package com.kjh.auth.signup.adapter.out.redis;

import com.kjh.auth.signup.application.exception.EmailVerificationException;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class EmailVerificationCodeAdapterTest {
    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    private final EmailVerificationCodeAdapter codes = new EmailVerificationCodeAdapter(redis, 100, 600);

    @Test
    void globalGuardUsesOneKeyAndTheConfiguredLimitWithoutAnEmailOrIp() {
        when(redis.execute(ArgumentMatchers.<RedisScript<Long>>any(), anyList(), anyString(), anyString()))
                .thenReturn(30L);
        assertThat(codes.countVerificationRequest("attempt")).isEqualTo(30);
        verify(redis).execute(ArgumentMatchers.<RedisScript<Long>>any(),
                eq(List.of("auth:{signup-email}:verify:global")), eq("attempt"), eq("600"));
    }

    @Test
    void missingGlobalGuardResultFailsClosed() {
        assertUnavailable();
    }

    @Test
    void unavailableRedisFailsClosed() {
        when(redis.execute(ArgumentMatchers.<RedisScript<Long>>any(), anyList(), anyString(), anyString()))
                .thenThrow(new DataAccessResourceFailureException("Test Redis outage"));
        assertUnavailable();
    }

    @Test
    void nonPositiveLimitsCannotDisableProtection() {
        for (int limit : new int[]{0, -1}) {
            assertThatThrownBy(() -> new EmailVerificationCodeAdapter(redis, 100, limit))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> new EmailVerificationCodeAdapter(redis, limit, 600))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }

    private void assertUnavailable() {
        assertThatThrownBy(() -> codes.countVerificationRequest("attempt"))
                .isInstanceOfSatisfying(EmailVerificationException.class, exception ->
                        assertThat(exception.error()).isEqualTo(EmailVerificationException.Error.SERVICE_UNAVAILABLE));
    }
}
