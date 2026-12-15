package com.kjh.auth.login.adapter.out.redis;

import com.kjh.auth.login.application.port.out.SessionStorePort;
import com.kjh.auth.login.domain.SessionStatus;
import io.lettuce.core.RedisClient;
import io.lettuce.core.RedisException;
import io.lettuce.core.ScriptOutputType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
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
            local concurrentUntil = tonumber(ARGV[6])
            local group = nil
            -- A generation shared by demo sessions lets revokeAll invalidate them without scanning keys.
            if concurrentUntil > now then
                group = previous and string.sub(previous, 1, 11) == 'concurrent:'
                    and previous or 'concurrent:' .. ARGV[2]
            end
            local replaced = 0
            if previous and previous ~= group then
                local old = ARGV[4] .. 'state:' .. previous
                local status = redis.call('HGET', old, 'status')
                local oldExpires = tonumber(redis.call('HGET', old, 'expiresAt') or '0')
                if status == 'ACTIVE' and oldExpires > now then
                    redis.call('HSET', old, 'status', 'SESSION_REPLACED')
                    replaced = 1
                end
            end
            redis.call('HSET', KEYS[2], 'accountId', ARGV[1], 'status', 'ACTIVE',
                'createdAt', tostring(now), 'expiresAt', ARGV[3], 'refreshHash', ARGV[5])
            redis.call('PEXPIREAT', KEYS[2], ARGV[3])
            redis.call('SET', KEYS[3], ARGV[2], 'PXAT', ARGV[3])
            if group then
                redis.call('HSET', KEYS[2], 'group', group, 'concurrentUntil', ARGV[6])
                redis.call('SET', KEYS[1], group, 'PXAT', ARGV[6])
            else
                redis.call('SET', KEYS[1], ARGV[2], 'PXAT', ARGV[3])
            end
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
            local group = redis.call('HGET', KEYS[2], 'group')
            if group then
                if tonumber(redis.call('HGET', KEYS[2], 'concurrentUntil') or '0') <= now then
                    return 'SESSION_EXPIRED'
                end
                if redis.call('GET', KEYS[1]) ~= group then return 'SESSION_LOGGED_OUT' end
                return 'ACTIVE'
            end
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
    private static final String FIND = """
            local session = redis.call('GET', KEYS[1])
            if not session then return {} end
            local values = redis.call('HMGET', ARGV[1] .. 'state:' .. session, 'accountId', 'expiresAt')
            if not values[1] or not values[2] then return {} end
            return {values[1], session, values[2]}
            """;
    // Rotated refresh keys stay until the session's absolute expiry and mark the token as used.
    // Sessions created before rotation have no refreshHash; their only token is treated as current.
    // A rotation also stores the sealed result in KEYS[3] for 60 seconds (never past the session expiry). The used
    // token resubmitted with the same operation hash gets it back while that record exists and its result is still
    // the current token. The record is dropped as soon as the next rotation happens (prevHash), so a result that
    // was already used is never replayed.
    private static final String ROTATE = """
            local session = redis.call('GET', KEYS[1])
            if not session then return {'SESSION_INVALID'} end
            local state = ARGV[1] .. 'state:' .. session
            local account = redis.call('HGET', state, 'accountId')
            if not account then return {'SESSION_INVALID'} end
            local time = redis.call('TIME')
            local now = tonumber(time[1]) * 1000 + math.floor(tonumber(time[2]) / 1000)
            local expires = redis.call('HGET', state, 'expiresAt')
            if tonumber(expires or '0') <= now then return {'SESSION_EXPIRED'} end
            local status = redis.call('HGET', state, 'status')
            if status ~= 'ACTIVE' then return {status} end
            local group = redis.call('HGET', state, 'group')
            if group then
                if tonumber(redis.call('HGET', state, 'concurrentUntil') or '0') <= now then
                    return {'SESSION_EXPIRED'}
                end
                if redis.call('GET', ARGV[1] .. 'account:' .. account) ~= group then
                    return {'SESSION_LOGGED_OUT'}
                end
            end
            local current = redis.call('HGET', state, 'refreshHash')
            if current and current ~= ARGV[2] then
                local stored = redis.call('HMGET', KEYS[3], 'operation', 'replay')
                if stored[1] == ARGV[4] and stored[2] then return {'ACTIVE', stored[2]} end
                redis.call('HSET', state, 'status', 'SESSION_COMPROMISED')
                local pointer = ARGV[1] .. 'account:' .. account
                if redis.call('GET', pointer) == session then redis.call('DEL', pointer) end
                return {'SESSION_COMPROMISED'}
            end
            if redis.call('EXISTS', KEYS[2]) ~= 0 then return false end
            local previous = redis.call('HGET', state, 'prevHash')
            if previous then redis.call('DEL', ARGV[1] .. 'replay:' .. previous) end
            redis.call('HSET', state, 'refreshHash', ARGV[3], 'prevHash', ARGV[2])
            redis.call('SET', KEYS[2], session, 'PXAT', expires)
            redis.call('HSET', KEYS[3], 'operation', ARGV[4], 'replay', ARGV[5])
            redis.call('PEXPIREAT', KEYS[3], math.min(now + 60000, tonumber(expires)))
            return {'ACTIVE'}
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
    private final UUID concurrentAccountId;
    private final Instant concurrentUntil;

    public RedisSessionStoreAdapter(RedisClient redis) {
        this(redis, null, Instant.EPOCH);
    }

    public RedisSessionStoreAdapter(RedisClient redis, UUID concurrentAccountId, Instant concurrentUntil) {
        if (redis.getOptions().isAutoReconnect()) {
            throw new IllegalArgumentException("Session storage requires a Redis client with reconnect disabled");
        }
        this.redis = redis;
        this.concurrentAccountId = concurrentAccountId;
        this.concurrentUntil = concurrentUntil;
    }

    @Override
    public boolean create(UUID accountId, UUID sessionId, String tokenHash, Instant expiresAt) {
        requireHash(tokenHash);
        try (var connection = redis.connect()) {
            Long result = connection.sync().eval(CREATE, ScriptOutputType.INTEGER,
                    new String[]{accountKey(accountId), stateKey(sessionId), refreshKey(tokenHash)},
                    accountId.toString(), sessionId.toString(), Long.toString(expiresAt.toEpochMilli()), PREFIX,
                    tokenHash, accountId.equals(concurrentAccountId)
                            ? Long.toString(concurrentUntil.toEpochMilli()) : "0");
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
    public Optional<StoredSession> find(String tokenHash) {
        requireHash(tokenHash);
        try (var connection = redis.connect()) {
            List<String> result = connection.sync().eval(FIND, ScriptOutputType.MULTI,
                    new String[]{refreshKey(tokenHash)}, PREFIX);
            if (result != null && result.isEmpty()) {
                return Optional.empty();
            }
            if (result != null && result.size() == 3) {
                return Optional.of(new StoredSession(UUID.fromString(result.get(0)), UUID.fromString(result.get(1)),
                        Instant.ofEpochMilli(Long.parseLong(result.get(2)))));
            }
        } catch (RedisException | IllegalArgumentException exception) {
            throw unavailable(exception);
        }
        throw new UnavailableException();
    }

    @Override
    public RotateResult rotate(String tokenHash, String newTokenHash, String operationHash, String replay) {
        requireHash(tokenHash);
        requireHash(newTokenHash);
        requireHash(operationHash);
        try (var connection = redis.connect()) {
            List<String> result = connection.sync().eval(ROTATE, ScriptOutputType.MULTI,
                    new String[]{refreshKey(tokenHash), refreshKey(newTokenHash), replayKey(tokenHash)}, PREFIX,
                    tokenHash, newTokenHash, operationHash, replay);
            if (result != null && !result.isEmpty()) {
                return new RotateResult(SessionStatus.valueOf(result.get(0)),
                        result.size() > 1 ? result.get(1) : null);
            }
        } catch (RedisException | IllegalArgumentException exception) {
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

    private static String replayKey(String tokenHash) {
        return PREFIX + "replay:" + tokenHash;
    }
}
