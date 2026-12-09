package com.kjh.auth.config;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.kjh.auth.account.adapter.out.mysql.AccountRepository;
import com.kjh.auth.account.adapter.out.mysql.LoginCredentialRepository;
import com.kjh.auth.account.domain.Email;
import com.kjh.auth.account.domain.LoginId;
import com.kjh.auth.recovery.application.exception.PasswordResetException;
import com.kjh.auth.recovery.application.port.out.PasswordResetCodeStore.Grant;
import com.kjh.auth.recovery.application.port.out.PasswordResetCommitPort;
import com.kjh.auth.recovery.application.service.PasswordResetService;
import java.util.Base64;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.transaction.PlatformTransactionManager;

class PasswordResetConfigTest {
    @Test
    void jwtDisabledModeStartsButCannotChangePasswordWithoutSessionRevocation() {
        new ApplicationContextRunner().withUserConfiguration(PasswordResetConfig.class)
                .withBean(AccountRepository.class, () -> mock(AccountRepository.class))
                .withBean(LoginCredentialRepository.class, () -> mock(LoginCredentialRepository.class))
                .withBean(StringRedisTemplate.class, () -> mock(StringRedisTemplate.class))
                .withBean(PlatformTransactionManager.class, () -> mock(PlatformTransactionManager.class))
                .withPropertyValues("auth.signup.email.from=auth@example.com",
                        "auth.signup.email.brevo-api-key=test-only-key",
                        "auth.signup.email.hmac-key=" + Base64.getEncoder().encodeToString(new byte[32]))
                .run(context -> {
                    assertNull(context.getStartupFailure());
                    assertNotNull(context.getBean(PasswordResetService.class));
                    var grant = new Grant(UUID.randomUUID(), new LoginId("guardian1"), new Email("owner@example.com"));
                    var error = assertThrows(PasswordResetException.class,
                            () -> context.getBean(PasswordResetCommitPort.class).reset(grant, "test-hash"));
                    assertEquals(PasswordResetException.Error.SERVICE_UNAVAILABLE, error.error());
                });
    }
}
