package com.kjh.auth.config;

import com.kjh.auth.login.adapter.out.redis.RedisBffSessionStoreAdapter;
import com.kjh.auth.login.application.port.in.BffSessionUseCase;
import com.kjh.auth.login.application.port.out.AccessTokenVerifier;
import com.kjh.auth.login.application.port.out.SessionStorePort;
import com.kjh.auth.login.application.service.BffSessionService;
import io.lettuce.core.RedisClient;
import java.time.Clock;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.ObjectMapper;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "auth.login.jwt.enabled", havingValue = "true")
class BffSessionConfig {
    @Bean
    BffSessionUseCase bffSessionUseCase(AccessTokenVerifier tokens, SessionStorePort sessions,
            @Qualifier("refreshTokenRedisClient") RedisClient redis, ObjectMapper json) {
        return new BffSessionService(tokens, sessions, new RedisBffSessionStoreAdapter(redis, json), Clock.systemUTC());
    }
}
