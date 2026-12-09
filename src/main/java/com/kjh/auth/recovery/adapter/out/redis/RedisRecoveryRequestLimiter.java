package com.kjh.auth.recovery.adapter.out.redis;

import com.kjh.auth.account.domain.Email;
import com.kjh.auth.recovery.application.exception.LoginIdRecoveryException;
import com.kjh.auth.recovery.application.exception.LoginIdRecoveryException.Error;
import com.kjh.auth.recovery.application.port.out.RecoveryRequestLimiter;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;

public final class RedisRecoveryRequestLimiter implements RecoveryRequestLimiter {
    private final String prefix;
    private static final RedisScript<Long> GLOBAL = RedisScript.of(
            new ClassPathResource("redis/count-verification-request.lua"), Long.class);
    private static final RedisScript<Long> EMAIL = RedisScript.of(
            new ClassPathResource("redis/count-recovery-email-request.lua"), Long.class);
    private final StringRedisTemplate redis;

    public RedisRecoveryRequestLimiter(StringRedisTemplate redis) {
        this(redis, "auth:recovery:login-id:");
    }

    public RedisRecoveryRequestLimiter(StringRedisTemplate redis, String prefix) {
        this.redis = redis;
        this.prefix = prefix;
    }

    @Override
    public void countGlobalRequest() {
        count(GLOBAL, prefix + "global", UUID.randomUUID().toString(), "100");
    }

    @Override
    public void countEmailRequest(Email email) {
        try {
            String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(email.value().getBytes(StandardCharsets.US_ASCII)));
            count(EMAIL, prefix + "email:" + hash, UUID.randomUUID().toString());
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("Cannot hash email lookup key", exception);
        }
    }

    private void count(RedisScript<Long> script, String key, String... args) {
        Long wait;
        try {
            wait = redis.execute(script, List.of(key), (Object[]) args);
        } catch (DataAccessException exception) {
            throw new LoginIdRecoveryException(Error.SERVICE_UNAVAILABLE, 0, exception);
        }
        if (wait == null || wait < 0) {
            throw new LoginIdRecoveryException(Error.SERVICE_UNAVAILABLE, 0);
        }
        if (wait > 0) {
            throw new LoginIdRecoveryException(Error.RATE_LIMITED, wait);
        }
    }
}
