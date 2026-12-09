package com.kjh.auth.recovery.adapter.out.redis;

import com.kjh.auth.account.domain.Email;
import com.kjh.auth.account.domain.LoginId;
import com.kjh.auth.recovery.application.exception.PasswordResetException;
import com.kjh.auth.recovery.application.exception.PasswordResetException.Error;
import com.kjh.auth.recovery.application.exception.LoginIdRecoveryException;
import com.kjh.auth.recovery.application.port.out.PasswordResetCodeStore;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.Optional;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;

public final class RedisPasswordResetCodeStore implements PasswordResetCodeStore {
    private static final String PREFIX = "auth:{password-reset}:";
    private static final RedisScript<Long> RESERVE = script("reserve-password-reset-code");
    private static final RedisScript<Long> COMPLETE = script("complete-email-code");
    private static final RedisScript<Long> VERIFY = script("verify-password-reset-code");
    private static final RedisScript<Long> COUNT = script("count-verification-request");
    private static final RedisScript<Long> CONSUME = script("consume-password-reset-grant");
    private final StringRedisTemplate redis;

    public RedisPasswordResetCodeStore(StringRedisTemplate redis) {
        this.redis = redis;
    }

    @Override
    public boolean reserve(Email email, String issuanceId, String digest) {
        long result = execute(RESERVE, keys(email), issuanceId, digest);
        if (result < 0) {
            throw new PasswordResetException(Error.SERVICE_UNAVAILABLE);
        }
        return result == 1;
    }

    @Override
    public boolean activate(Email email, String issuanceId, String digest) {
        return execute(COMPLETE, keys(email), issuanceId, digest) == 1;
    }

    @Override
    public void cancel(Email email, String issuanceId) {
        execute(COMPLETE, keys(email), issuanceId, "");
    }

    @Override
    public void countVerificationRequest() {
        requireWithinLimit(execute(COUNT, List.of(PREFIX + "verify:global"), UUID.randomUUID().toString(), "600"));
    }

    @Override
    public boolean verify(String codeDigest, String tokenDigest, Grant grant) {
        List<String> emailKeys = keys(grant.email());
        long result = execute(VERIFY, List.of(emailKeys.get(1), emailKeys.get(1) + ":attempts",
                        PREFIX + "token:" + tokenDigest, emailKeys.get(1) + ":grant"),
                UUID.randomUUID().toString(), codeDigest, grant.accountId().toString(),
                grant.loginId().value(), grant.email().value(), PREFIX + "token:", tokenDigest);
        requireWithinLimit(result);
        return result == 0;
    }

    @Override
    public void countResetRequest() {
        requireWithinLimit(execute(COUNT, List.of(PREFIX + "reset:global"), UUID.randomUUID().toString(), "600"));
    }

    @Override
    public Optional<Grant> findGrant(String tokenDigest) {
        try {
            var values = redis.opsForHash().entries(PREFIX + "token:" + tokenDigest);
            if (values.isEmpty()) {
                return Optional.empty();
            }
            if (!(values.get("accountId") instanceof String accountId)
                    || !(values.get("loginId") instanceof String loginId)
                    || !(values.get("email") instanceof String email)) {
                throw new PasswordResetException(Error.SERVICE_UNAVAILABLE);
            }
            return Optional.of(new Grant(UUID.fromString(accountId), new LoginId(loginId), new Email(email)));
        } catch (DataAccessException | IllegalArgumentException exception) {
            throw new PasswordResetException(Error.SERVICE_UNAVAILABLE, exception);
        }
    }

    @Override
    public boolean consumeGrant(String tokenDigest, Grant grant) {
        List<String> emailKeys = keys(grant.email());
        return execute(CONSUME, List.of(PREFIX + "token:" + tokenDigest, emailKeys.get(1), emailKeys.get(0),
                        emailKeys.get(1) + ":grant"), tokenDigest, grant.accountId().toString(),
                grant.loginId().value(), grant.email().value()) == 1;
    }

    private static void requireWithinLimit(long wait) {
        if (wait > 0) {
            throw new LoginIdRecoveryException(LoginIdRecoveryException.Error.RATE_LIMITED, wait);
        }
    }

    private long execute(RedisScript<Long> script, List<String> keys, String... args) {
        try {
            Long result = redis.execute(script, keys, (Object[]) args);
            if (result != null) {
                return result;
            }
        } catch (DataAccessException exception) {
            throw new PasswordResetException(Error.SERVICE_UNAVAILABLE, exception);
        }
        throw new PasswordResetException(Error.SERVICE_UNAVAILABLE);
    }

    private static List<String> keys(Email email) {
        try {
            String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(email.value().getBytes(StandardCharsets.US_ASCII)));
            return List.of(PREFIX + "pending:" + hash, PREFIX + "code:" + hash);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("Cannot hash password reset lookup key", exception);
        }
    }

    private static RedisScript<Long> script(String name) {
        return RedisScript.of(new ClassPathResource("redis/" + name + ".lua"), Long.class);
    }
}
