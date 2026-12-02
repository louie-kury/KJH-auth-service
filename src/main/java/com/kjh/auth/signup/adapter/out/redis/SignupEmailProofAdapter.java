package com.kjh.auth.signup.adapter.out.redis;

import com.kjh.auth.signup.application.exception.CaregiverSignupException;
import com.kjh.auth.signup.application.exception.EmailVerificationException;
import com.kjh.auth.signup.application.exception.EmailVerificationException.Error;
import com.kjh.auth.signup.application.port.out.SignupEmailProofConsumer;
import com.kjh.auth.signup.application.port.out.SignupEmailProofStore;
import com.kjh.auth.account.domain.Email;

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
    private static final String CLAIM_KEY_PREFIX = "auth:{signup-email}:proof-claim:";
    private static final String VALUE_PREFIX = "CAREGIVER_SIGNUP\n";
    private static final Duration LIFETIME = Duration.ofMinutes(10);
    private static final RedisScript<Long> CLAIM = RedisScript.of("""
            if redis.call('TYPE', KEYS[1]).ok ~= 'string' then
                return 0
            end
            local stored = redis.call('GET', KEYS[1])
            local ttl = redis.call('PTTL', KEYS[1])
            if not stored or ttl <= 0 then
                return 0
            end
            if stored == ARGV[1] then
                if redis.call('SET', KEYS[2], ARGV[3], 'NX', 'PX', ttl) then
                    return 1
                end
                return -2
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
    private static final RedisScript<Long> CONSUME = RedisScript.of("""
            if redis.call('TYPE', KEYS[2]).ok ~= 'string' or redis.call('GET', KEYS[2]) ~= ARGV[2] then
                return 0
            end
            local proofType = redis.call('TYPE', KEYS[1]).ok
            if proofType == 'none' or (proofType == 'string' and redis.call('GET', KEYS[1]) == ARGV[1]) then
                return redis.call('DEL', KEYS[1], KEYS[2])
            end
            return 0
            """, Long.class);
    private static final RedisScript<Long> RELEASE = RedisScript.of("""
            if redis.call('TYPE', KEYS[1]).ok == 'string' and redis.call('GET', KEYS[1]) == ARGV[1] then
                return redis.call('DEL', KEYS[1])
            end
            return 0
            """, Long.class);
    private static final RedisScript<Long> REVOKE = RedisScript.of("""
            if redis.call('TYPE', KEYS[1]).ok ~= 'string' then
                return 0
            end
            local stored = redis.call('GET', KEYS[1])
            local prefix = ARGV[1]
            if not stored or string.sub(stored, 1, #prefix) ~= prefix then
                return 0
            end
            local email = string.sub(stored, #prefix + 1)
            if email == '' or string.find(email, '[\\r\\n]') then
                return 0
            end
            return redis.call('DEL', KEYS[1])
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
    public boolean claim(Email email, byte[] proofHash, String owner) {
        try {
            Long result = redis.execute(CLAIM, List.of(key(proofHash), claimKey(proofHash)),
                    value(email), VALUE_PREFIX, owner);
            if (result == null || result == -2) {
                throw new CaregiverSignupException(CaregiverSignupException.Error.SERVICE_UNAVAILABLE);
            }
            if (result == -1) {
                throw new CaregiverSignupException(CaregiverSignupException.Error.EMAIL_VERIFICATION_EMAIL_MISMATCH);
            }
            return result == 1;
        } catch (DataAccessException exception) {
            LOGGER.warn("Signup email proof Redis claim failed ({})", exception.getClass().getSimpleName());
            throw new CaregiverSignupException(CaregiverSignupException.Error.SERVICE_UNAVAILABLE);
        }
    }

    @Override
    public void consume(Email email, byte[] proofHash, String owner) {
        try {
            Long result = redis.execute(CONSUME, List.of(key(proofHash), claimKey(proofHash)), value(email), owner);
            if (result == null) {
                LOGGER.warn("Signup email proof Redis consumption result unavailable");
            }
        } catch (DataAccessException exception) {
            // 가입은 이미 커밋됐으므로 삭제 장애가 성공 응답을 바꾸지 않는다.
            LOGGER.warn("Signup email proof Redis consumption failed ({})", exception.getClass().getSimpleName());
        }
    }

    @Override
    public void release(byte[] proofHash, String owner) {
        try {
            Long result = redis.execute(RELEASE, List.of(claimKey(proofHash)), owner);
            if (result == null) {
                LOGGER.warn("Signup email proof Redis release result unavailable");
            }
        } catch (DataAccessException exception) {
            LOGGER.warn("Signup email proof Redis release failed ({})", exception.getClass().getSimpleName());
        }
    }

    @Override
    public void revoke(byte[] proofHash) {
        try {
            Long result = redis.execute(REVOKE, List.of(key(proofHash)), VALUE_PREFIX);
            if (result == null) {
                throw new EmailVerificationException(Error.SERVICE_UNAVAILABLE);
            }
        } catch (DataAccessException exception) {
            LOGGER.warn("Signup email proof Redis revocation failed ({})", exception.getClass().getSimpleName());
            throw new EmailVerificationException(Error.SERVICE_UNAVAILABLE);
        }
    }

    private static String key(byte[] proofHash) {
        return KEY_PREFIX + HexFormat.of().formatHex(proofHash);
    }

    private static String claimKey(byte[] proofHash) {
        return CLAIM_KEY_PREFIX + HexFormat.of().formatHex(proofHash);
    }

    private static String value(Email email) {
        return VALUE_PREFIX + email.value();
    }
}
