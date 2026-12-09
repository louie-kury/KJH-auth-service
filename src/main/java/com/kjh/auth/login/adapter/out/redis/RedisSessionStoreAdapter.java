package com.kjh.auth.login.adapter.out.redis;

import com.kjh.auth.login.application.port.out.SessionStorePort;
import com.kjh.auth.login.domain.SessionStatus;
import io.lettuce.core.RedisClient;
import io.lettuce.core.RedisException;
import io.lettuce.core.ScriptOutputType;
import java.time.Instant;
import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class RedisSessionStoreAdapter implements SessionStorePort {
    private static final Logger LOGGER = LoggerFactory.getLogger(RedisSessionStoreAdapter.class);
    private static final Pattern TOKEN_HASH = Pattern.compile("[0-9a-f]{64}");
    private static final String PREFIX = "auth:session:";
    // All keys share a standalone primary; scripts serialize replacement, checking and logout.
    private static final String CREATE = """
            local time = redis.call('TIME')
            local now = tonumber(time[1]) * 1000 + math.floor(tonumber(time[2]) / 1000)
            local expires = tonumber(ARGV[3])
            if expires <= now or redis.call('EXISTS', KEYS[2], KEYS[3]) ~= 0 then return -1 end
            local previous = redis.call('GET', KEYS[1])
            local replaced = 0
            if previous then
                local old = ARGV[4] .. 'state:' .. previous
                local status = redis.call('HGET', old, 'status')
                local oldExpires = tonumber(redis.call('HGET', old, 'expiresAt') or '0')
                if status == 'ACTIVE' and oldExpires > now then
                    redis.call('HSET', old, 'status', 'SESSION_REPLACED')
                    replaced = 1
                end
            end
            redis.call('HSET', KEYS[2], 'accountId', ARGV[1], 'status', 'ACTIVE',
                'createdAt', tostring(now), 'expiresAt', ARGV[3])
            redis.call('PEXPIREAT', KEYS[2], ARGV[3])
            redis.call('SET', KEYS[3], ARGV[2], 'PXAT', ARGV[3])
            redis.call('SET', KEYS[1], ARGV[2], 'PXAT', ARGV[3])
            return replaced
            """;
    private static final String CHECK = """
            local account = redis.call('HGET', KEYS[2], 'accountId')
            if not account or account ~= ARGV[1] then return 'SESSION_INVALID' end
            local time = redis.call('TIME')
            local now = tonumber(time[1]) * 1000 + math.floor(tonumber(time[2]) / 1000)
            local expires = tonumber(redis.call('HGET', KEYS[2], 'expiresAt') or '0')
            if expires <= now then return 'SESSION_EXPIRED' end
            local status = redis.call('HGET', KEYS[2], 'status')
            if status ~= 'ACTIVE' then return status end
            if redis.call('GET', KEYS[1]) ~= ARGV[2] then return 'SESSION_INVALID' end
            return 'ACTIVE'
            """;
    private static final String LOGOUT = """
            local session = redis.call('GET', KEYS[1])
            if not session then return 1 end
            local state = ARGV[1] .. 'state:' .. session
            local account = redis.call('HGET', state, 'accountId')
            if not account then return 1 end
            if redis.call('HGET', state, 'status') == 'ACTIVE' then
                redis.call('HSET', state, 'status', 'SESSION_LOGGED_OUT')
            end
            local current = ARGV[1] .. 'account:' .. account
            if redis.call('GET', current) == session then redis.call('DEL', current) end
            return 1
            """;
    private static final String REVOKE_ALL = """
            local session = redis.call('GET', KEYS[1])
            if not session then return 1 end
            local state = ARGV[1] .. 'state:' .. session
            if redis.call('HGET', state, 'status') == 'ACTIVE' then
                redis.call('HSET', state, 'status', 'SESSION_LOGGED_OUT')
            end
            redis.call('DEL', KEYS[1])
            return 1
            """;
    private final RedisClient redis;

    public RedisSessionStoreAdapter(RedisClient redis) {
        if (redis.getOptions().isAutoReconnect()) {
            throw new IllegalArgumentException("Session storage requires a Redis client with reconnect disabled");
        }
        this.redis = redis;
    }

    @Override
    public boolean create(UUID accountId, UUID sessionId, String tokenHash, Instant expiresAt) {
        requireHash(tokenHash);
        try (var connection = redis.connect()) {
            Long result = connection.sync().eval(CREATE, ScriptOutputType.INTEGER,
                    new String[]{accountKey(accountId), stateKey(sessionId), refreshKey(tokenHash)},
                    accountId.toString(), sessionId.toString(), Long.toString(expiresAt.toEpochMilli()), PREFIX);
            if (result != null && (result == 0 || result == 1)) {
                return result == 1;
            }
        } catch (RedisException exception) {
            throw unavailable(exception);
        }
        throw new UnavailableException();
    }

    @Override
    public SessionStatus check(UUID accountId, UUID sessionId) {
        try (var connection = redis.connect()) {
            String result = connection.sync().eval(CHECK, ScriptOutputType.VALUE,
                    new String[]{accountKey(accountId), stateKey(sessionId)},
                    accountId.toString(), sessionId.toString());
            if (result != null) {
                return SessionStatus.valueOf(result);
            }
        } catch (RedisException | IllegalArgumentException exception) {
            throw unavailable(exception);
        }
        throw new UnavailableException();
    }

    @Override
    public void logout(String tokenHash) {
        requireHash(tokenHash);
        try (var connection = redis.connect()) {
            Long result = connection.sync().eval(LOGOUT, ScriptOutputType.INTEGER,
                    new String[]{refreshKey(tokenHash)}, PREFIX);
            if (Long.valueOf(1).equals(result)) {
                return;
            }
        } catch (RedisException exception) {
            throw unavailable(exception);
        }
        throw new UnavailableException();
    }

    @Override
    public void revokeAll(UUID accountId) {
        try (var connection = redis.connect()) {
            Long result = connection.sync().eval(REVOKE_ALL, ScriptOutputType.INTEGER,
                    new String[]{accountKey(accountId)}, PREFIX);
            if (Long.valueOf(1).equals(result)) {
                return;
            }
        } catch (RedisException exception) {
            throw unavailable(exception);
        }
        throw new UnavailableException();
    }

    private static UnavailableException unavailable(Exception exception) {
        LOGGER.warn("Session storage failed ({})", exception.getClass().getSimpleName());
        return new UnavailableException(exception);
    }

    private static void requireHash(String tokenHash) {
        if (!TOKEN_HASH.matcher(tokenHash).matches()) {
            throw new IllegalArgumentException("Refresh token hash must be a lowercase SHA-256 hex digest");
        }
    }

    private static String accountKey(UUID accountId) {
        return PREFIX + "account:" + accountId;
    }

    private static String stateKey(UUID sessionId) {
        return PREFIX + "state:" + sessionId;
    }

    private static String refreshKey(String tokenHash) {
        return PREFIX + "refresh:" + tokenHash;
    }
}
