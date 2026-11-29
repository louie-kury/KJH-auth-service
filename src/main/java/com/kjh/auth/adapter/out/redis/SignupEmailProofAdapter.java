package com.kjh.auth.adapter.out.redis;

import com.kjh.auth.application.exception.CaregiverSignupException;
import com.kjh.auth.application.exception.EmailVerificationException;
import com.kjh.auth.application.exception.EmailVerificationException.Error;
import com.kjh.auth.application.port.out.SignupEmailProofConsumer;
import com.kjh.auth.application.port.out.SignupEmailProofStore;
import com.kjh.auth.domain.model.Email;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;

import java.time.Duration;
import java.util.HexFormat;
import java.util.List;

public final class SignupEmailProofAdapter implements SignupEmailProofStore, SignupEmailProofConsumer {

    private static final Logger LOGGER = LoggerFactory.getLogger(SignupEmailProofAdapter.class);
    private static final String KEY_PREFIX = "auth:{signup-email}:proof:";
    private static final String VALUE_PREFIX = "CAREGIVER_SIGNUP\n";
    private static final Duration LIFETIME = Duration.ofMinutes(10);
    private static final RedisScript<Long> CONSUME = RedisScript.of("""
            if redis.call('TYPE', KEYS[1]).ok ~= 'string' then
                return 0
            end
            local stored = redis.call('GET', KEYS[1])
            if not stored or redis.call('PTTL', KEYS[1]) <= 0 then
                return 0
            end
            if stored == ARGV[1] then
                return redis.call('DEL', KEYS[1])
            end
            local prefix = ARGV[2]
            if string.sub(stored, 1, #prefix) ~= prefix then
                return 0
            end
            local email = string.sub(stored, #prefix + 1)
            if email == '' or string.find(email, '[\\r\\n]') then
                return 0
            end
            return -1
            """, Long.class);

    private final StringRedisTemplate redis;

    public SignupEmailProofAdapter(StringRedisTemplate redis) {
        this.redis = redis;
    }

    @Override
    public void save(Email email, byte[] proofHash) {
        try {
            redis.opsForValue().set(key(proofHash), value(email), LIFETIME);
        } catch (DataAccessException exception) {
            LOGGER.warn("Signup email proof Redis save failed ({})", exception.getClass().getSimpleName());
            throw new EmailVerificationException(Error.SERVICE_UNAVAILABLE);
        }
    }

    @Override
    public boolean consume(Email email, byte[] proofHash) {
        try {
            Long result = redis.execute(CONSUME, List.of(key(proofHash)), value(email), VALUE_PREFIX);
            if (result == null) {
                throw new CaregiverSignupException(CaregiverSignupException.Error.SERVICE_UNAVAILABLE);
            }
            if (result == -1) {
                throw new CaregiverSignupException(CaregiverSignupException.Error.EMAIL_VERIFICATION_EMAIL_MISMATCH);
            }
            return result == 1;
        } catch (DataAccessException exception) {
            LOGGER.warn("Signup email proof Redis consumption failed ({})", exception.getClass().getSimpleName());
            throw new CaregiverSignupException(CaregiverSignupException.Error.SERVICE_UNAVAILABLE);
        }
    }

    private static String key(byte[] proofHash) {
        return KEY_PREFIX + HexFormat.of().formatHex(proofHash);
    }

    private static String value(Email email) {
        return VALUE_PREFIX + email.value();
    }
}
