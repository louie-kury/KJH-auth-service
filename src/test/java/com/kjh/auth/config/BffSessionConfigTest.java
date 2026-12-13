package com.kjh.auth.config;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.kjh.auth.login.application.port.in.BffSessionUseCase;
import com.kjh.auth.login.application.port.out.AccessTokenVerifier;
import com.kjh.auth.login.application.port.out.SessionStorePort;
import io.lettuce.core.RedisClient;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import tools.jackson.databind.ObjectMapper;

class BffSessionConfigTest {
    @Test
    void enablesBffStorageOnlyWithLoginAndReusesExistingRedisWithoutConnectingAtStartup() {
        var redis = mock(RedisClient.class);
        var context = new ApplicationContextRunner().withUserConfiguration(BffSessionConfig.class)
                .withBean("refreshTokenRedisClient", RedisClient.class, () -> redis)
                .withBean(AccessTokenVerifier.class, () -> mock(AccessTokenVerifier.class))
                .withBean(SessionStorePort.class, () -> mock(SessionStorePort.class))
                .withBean(ObjectMapper.class, ObjectMapper::new);
        context.withPropertyValues("auth.login.jwt.enabled=false").run(result -> {
            assertNull(result.getStartupFailure());
            assertEquals(0, result.getBeansOfType(BffSessionUseCase.class).size());
        });
        context.withPropertyValues("auth.login.jwt.enabled=true").run(result -> {
            assertNull(result.getStartupFailure());
            assertNotNull(result.getBean(BffSessionUseCase.class));
        });
        verify(redis, never()).connect();
    }
}
