package com.kjh.auth.config;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.kjh.auth.account.adapter.out.mysql.LoginCredentialRepository;
import com.kjh.auth.account.adapter.out.mysql.LoginCredentialSnapshot;
import io.lettuce.core.ClientOptions;
import io.lettuce.core.RedisClient;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class DemoSessionConfigTest {
    private final LoginConfig config = new LoginConfig();
    private final LoginCredentialRepository credentials = mock(LoginCredentialRepository.class);
    private final RedisClient redis = mock(RedisClient.class);

    DemoSessionConfigTest() {
        when(redis.getOptions()).thenReturn(ClientOptions.builder().autoReconnect(false).build());
    }

    @Test
    void disabledOrExpiredDemoDoesNotLookUpAnAccountOrConnectToRedis() {
        assertNotNull(config.sessionStore(redis, credentials, "", ""));
        assertNotNull(config.sessionStore(redis, credentials, "test", Instant.EPOCH.toString()));
        verifyNoInteractions(credentials);
        verify(redis, never()).connect();
    }

    @Test
    void partialOrInvalidConfigurationFailsClosed() {
        String deadline = Instant.now().plusSeconds(3600).toString();
        assertThrows(IllegalArgumentException.class, () -> config.sessionStore(redis, credentials, "test", ""));
        assertThrows(IllegalArgumentException.class, () -> config.sessionStore(redis, credentials, "", deadline));
        assertThrows(java.time.format.DateTimeParseException.class,
                () -> config.sessionStore(redis, credentials, "test", "tomorrow"));
        verifyNoInteractions(credentials);
    }

    @Test
    void activeDemoRequiresAnExistingEligibleAccount() {
        String deadline = Instant.now().plusSeconds(3600).toString();
        when(credentials.findForLogin("test")).thenReturn(Optional.empty());
        assertThrows(IllegalArgumentException.class, () -> config.sessionStore(redis, credentials, "test", deadline));
        when(credentials.findForLogin("test")).thenReturn(Optional.of(new LoginCredentialSnapshot(
                1L, UUID.randomUUID().toString(), "hash", false, null)));
        assertThrows(IllegalArgumentException.class, () -> config.sessionStore(redis, credentials, "test", deadline));
        when(credentials.findForLogin("test")).thenReturn(Optional.of(new LoginCredentialSnapshot(
                1L, UUID.randomUUID().toString(), "hash", true, null)));
        assertNotNull(config.sessionStore(redis, credentials, "test", deadline));
        verify(redis, never()).connect();
    }
}
