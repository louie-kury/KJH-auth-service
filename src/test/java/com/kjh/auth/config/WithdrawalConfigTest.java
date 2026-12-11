package com.kjh.auth.config;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.kjh.auth.account.adapter.out.mysql.AccountRepository;
import com.kjh.auth.account.adapter.out.mysql.LoginCredentialRepository;
import com.kjh.auth.account.adapter.out.mysql.SocialAuthRepository;
import com.kjh.auth.account.adapter.out.mysql.UserProfileRepository;
import com.kjh.auth.signup.adapter.out.http.GatewayMemberProfileAdapter;
import com.kjh.auth.withdrawal.adapter.in.scheduling.WithdrawalRetryScheduler;
import com.kjh.auth.withdrawal.application.port.in.WithdrawAccountUseCase;
import com.kjh.auth.withdrawal.application.port.out.WithdrawalStorePort;
import com.kjh.auth.withdrawal.application.port.out.WithdrawalStorePort.PendingWithdrawal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.transaction.PlatformTransactionManager;

class WithdrawalConfigTest {
    @ParameterizedTest
    @ValueSource(strings = {"false", "unset"})
    void pendingCleanupContinuesWithoutJwtKeysOrSessions(String enabled) {
        UUID account = UUID.randomUUID();
        var pending = mock(WithdrawalStorePort.class);
        var member = mock(GatewayMemberProfileAdapter.class);
        when(pending.pendingUpperId()).thenReturn(10L);
        when(pending.pendingAfter(0, 10, 100)).thenReturn(List.of(new PendingWithdrawal(10, account)));
        when(member.withdrawProfile(account)).thenReturn(false, true);
        var runner = new ApplicationContextRunner()
                .withUserConfiguration(WithdrawalConfig.class, WithdrawalRetryScheduler.class)
                .withBean(AccountRepository.class, () -> mock(AccountRepository.class))
                .withBean(LoginCredentialRepository.class, () -> mock(LoginCredentialRepository.class))
                .withBean(UserProfileRepository.class, () -> mock(UserProfileRepository.class))
                .withBean(SocialAuthRepository.class, () -> mock(SocialAuthRepository.class))
                .withBean(PlatformTransactionManager.class, () -> mock(PlatformTransactionManager.class))
                .withBean(GatewayMemberProfileAdapter.class, () -> member)
                .withBean("pendingStore", WithdrawalStorePort.class, () -> pending, bean -> bean.setPrimary(true));
        if (!"unset".equals(enabled)) {
            runner = runner.withPropertyValues("auth.login.jwt.enabled=" + enabled);
        }
        runner.run(context -> {
            assertNull(context.getStartupFailure());
            assertTrue(context.getBeansOfType(WithdrawAccountUseCase.class).isEmpty());
            var scheduler = context.getBean(WithdrawalRetryScheduler.class);
            scheduler.retry();
            verify(pending, never()).completeCleanup(account);
            scheduler.retry();
            verify(member, times(2)).withdrawProfile(account);
            verify(pending).completeCleanup(account);
        });
    }
}
