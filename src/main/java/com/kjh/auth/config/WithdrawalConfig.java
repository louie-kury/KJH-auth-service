package com.kjh.auth.config;

import com.kjh.auth.account.adapter.out.mysql.AccountRepository;
import com.kjh.auth.account.adapter.out.mysql.LoginCredentialRepository;
import com.kjh.auth.account.adapter.out.mysql.SocialAuthRepository;
import com.kjh.auth.account.adapter.out.mysql.UserProfileRepository;
import com.kjh.auth.account.adapter.out.mysql.MysqlWithdrawalStoreAdapter;
import com.kjh.auth.common.adapter.out.crypto.Argon2PasswordHashAdapter;
import com.kjh.auth.login.application.port.out.AccessTokenVerifier;
import com.kjh.auth.login.application.port.out.SessionStorePort;
import com.kjh.auth.signup.adapter.out.http.GatewayMemberProfileAdapter;
import com.kjh.auth.withdrawal.application.port.out.WithdrawalStorePort;
import com.kjh.auth.withdrawal.application.service.WithdrawalService;
import com.kjh.auth.withdrawal.application.service.WithdrawalCleanupService;
import java.time.Clock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;

@Configuration(proxyBeanMethods = false)
class WithdrawalConfig {
    @Bean
    WithdrawalStorePort withdrawalStore(AccountRepository accounts, LoginCredentialRepository credentials,
            UserProfileRepository profiles, SocialAuthRepository socialAuths, PlatformTransactionManager transactions) {
        return new MysqlWithdrawalStoreAdapter(accounts, credentials, profiles, socialAuths, transactions,
                Clock.systemUTC());
    }

    @Bean
    @ConditionalOnProperty(name = "auth.login.jwt.enabled", havingValue = "true")
    WithdrawalService withdrawalService(AccessTokenVerifier identities, WithdrawalStorePort accounts,
            SessionStorePort sessions) {
        return new WithdrawalService(identities, accounts, sessions, new Argon2PasswordHashAdapter(), Clock.systemUTC());
    }

    @Bean
    WithdrawalCleanupService withdrawalCleanupService(WithdrawalStorePort accounts,
            GatewayMemberProfileAdapter member) {
        return new WithdrawalCleanupService(accounts, member);
    }
}
