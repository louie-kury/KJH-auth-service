package com.kjh.auth.config;

import static org.junit.jupiter.api.Assertions.*;

import com.kjh.auth.login.adapter.in.web.SessionCallerFilter;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import tools.jackson.databind.ObjectMapper;

class SessionConfigurationTest {
    private final ApplicationContextRunner context = new ApplicationContextRunner()
            .withUserConfiguration(SessionCallerFilter.class).withBean(ObjectMapper.class, ObjectMapper::new);

    @Test
    void disabledLoginDoesNotRequireSessionSecret() {
        context.withPropertyValues("auth.login.jwt.enabled=false").run(result -> {
            assertNull(result.getStartupFailure());
            assertFalse(result.containsBean("sessionCallerFilter"));
        });
    }

    @Test
    void enabledLoginFailsClosedWithoutSecret() {
        context.withPropertyValues("auth.login.jwt.enabled=true").run(result ->
                assertNotNull(result.getStartupFailure()));
    }

    @Test
    void explicitSecretEnablesCallerAuthentication() {
        context.withPropertyValues("auth.login.jwt.enabled=true",
                        "AUTH_SESSION_INTERNAL_KEY=test-only-key-for-context-0000000000")
                .run(result -> {
                    assertNull(result.getStartupFailure());
                    assertNotNull(result.getBean(SessionCallerFilter.class));
                });
    }
}
