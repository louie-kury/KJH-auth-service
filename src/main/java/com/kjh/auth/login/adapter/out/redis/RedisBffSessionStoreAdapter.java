package com.kjh.auth.login.adapter.out.redis;

import com.kjh.auth.login.application.port.out.BffSessionStorePort;
import com.kjh.auth.login.domain.BffSession;
import io.lettuce.core.RedisClient;
import io.lettuce.core.RedisException;
import io.lettuce.core.ScriptOutputType;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

public final class RedisBffSessionStoreAdapter implements BffSessionStorePort {
    private static final Logger LOGGER = LoggerFactory.getLogger(RedisBffSessionStoreAdapter.class);
    private static final String PREFIX = "louie:bff:session:";
    private static final String CREATE = """
            if tonumber(ARGV[2]) <= tonumber(redis.call('TIME')[1]) then return 0 end
            local saved = redis.call('SET', KEYS[1], ARGV[1], 'EXAT', ARGV[2], 'NX')
            if saved then return 1 end
            return 0
            """;
    private final RedisClient redis;
    private final ObjectMapper json;

    public RedisBffSessionStoreAdapter(RedisClient redis, ObjectMapper json) {
        this.redis = redis;
        this.json = json;
    }

    @Override
    public boolean create(String sessionIdHash, BffSession session) {
        String key = key(sessionIdHash);
        try (var connection = redis.connect()) {
            Long result = connection.sync().eval(CREATE, ScriptOutputType.INTEGER, new String[]{key},
                    json.writeValueAsString(session), Long.toString(session.expiresAt()));
            if (result == null) {
                throw new UnavailableException();
            }
            return result == 1;
        } catch (RedisException | JacksonException exception) {
            throw unavailable(exception);
        }
    }

    @Override
    public Optional<BffSession> read(String sessionIdHash) {
        String key = key(sessionIdHash);
        try (var connection = redis.connect()) {
            String value = connection.sync().get(key);
            if (value == null) {
                return Optional.empty();
            }
            BffSession session = json.readValue(value, BffSession.class);
            if (session == null) {
                throw new UnavailableException();
            }
            return Optional.of(session);
        } catch (RedisException | JacksonException | IllegalArgumentException exception) {
            throw unavailable(exception);
        }
    }

    @Override
    public void delete(String sessionIdHash) {
        String key = key(sessionIdHash);
        try (var connection = redis.connect()) {
            if (connection.sync().del(key) == null) {
                throw new UnavailableException();
            }
        } catch (RedisException exception) {
            throw unavailable(exception);
        }
    }

    private static String key(String hash) {
        if (hash == null || !hash.matches("[0-9a-f]{64}")) {
            throw new IllegalArgumentException("Invalid session hash");
        }
        return PREFIX + hash;
    }

    private static UnavailableException unavailable(Exception exception) {
        LOGGER.warn("BFF session storage failed ({})", exception.getClass().getSimpleName());
        return new UnavailableException(exception);
    }
}
