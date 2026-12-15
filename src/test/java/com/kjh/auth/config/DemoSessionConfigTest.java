package com.kjh.auth.config;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.kjh.auth.account.adapter.out.mysql.LoginCredentialRepository;
import com.kjh.auth.account.adapter.out.mysql.LoginCredentialSnapshot;
import com.kjh.auth.login.application.port.out.SessionStorePort;
import io.lettuce.core.ClientOptions;
import io.lettuce.core.RedisClient;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

class DemoSessionConfigTest {
    private final LoginConfig config = new LoginConfig();
    private final LoginCredentialRepository credentials = mock(LoginCredentialRepository.class);
    private final RedisClient redis = mock(RedisClient.class);
    private final Clock clock = Clock.systemUTC();

    DemoSessionConfigTest() {
        when(redis.getOptions()).thenReturn(ClientOptions.builder().autoReconnect(false).build());
    }

    private SessionStorePort store(String loginId, String expiresAt) {
        return config.sessionStore(redis, credentials, new DemoLoginProperties(loginId, expiresAt), clock);
    }

    @Test
    void disabledOrExpiredDemoDoesNotLookUpAnAccountOrConnectToRedis() {
        assertNotNull(store("", ""));
        assertNotNull(store("test", Instant.EPOCH.toString()));
        verifyNoInteractions(credentials);
        verify(redis, never()).connect();
    }

    @Test
    void partialOrInvalidConfigurationFailsClosed() {
        String deadline = clock.instant().plusSeconds(3600).toString();
        assertThrows(IllegalArgumentException.class, () -> store("test", ""));
        assertThrows(IllegalArgumentException.class, () -> store("", deadline));
        assertThrows(java.time.format.DateTimeParseException.class,
                () -> store("test", "tomorrow"));
        verifyNoInteractions(credentials);
    }

    @Test
    void activeDemoRequiresAnExistingEligibleAccount() {
        String deadline = clock.instant().plusSeconds(3600).toString();
        when(credentials.findForLogin("test")).thenReturn(Optional.empty());
        assertThrows(IllegalArgumentException.class, () -> store("test", deadline));
        when(credentials.findForLogin("test")).thenReturn(Optional.of(new LoginCredentialSnapshot(
                1L, UUID.randomUUID().toString(), "hash", false, null)));
        assertThrows(IllegalArgumentException.class, () -> store("test", deadline));
        when(credentials.findForLogin("test")).thenReturn(Optional.of(new LoginCredentialSnapshot(
                1L, UUID.randomUUID().toString(), "hash", true, null)));
        assertNotNull(store("test", deadline));
        verify(redis, never()).connect();
    }

    @Test
    void bindsPropertiesAndTreatsMissingValuesAsDisabled() {
        var bound = new Binder(new MapConfigurationPropertySource(Map.of(
                "auth.login.demo.login-id", "test", "auth.login.demo.expires-at", "2026-12-16T08:59:01Z")))
                .bind("auth.login.demo", DemoLoginProperties.class).get();
        assertEquals(new DemoLoginProperties("test", "2026-12-16T08:59:01Z"), bound);
        assertFalse(new Binder(new MapConfigurationPropertySource(Map.of()))
                .bindOrCreate("auth.login.demo", DemoLoginProperties.class).isConfigured());
    }
}
