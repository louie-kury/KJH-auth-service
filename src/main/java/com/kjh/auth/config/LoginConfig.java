package com.kjh.auth.config;

import com.kjh.auth.common.adapter.out.crypto.Argon2PasswordHashAdapter;
import com.kjh.auth.account.adapter.out.mysql.MysqlLoginCredentialCommit;
import com.kjh.auth.account.adapter.out.mysql.MysqlLoginCredentialLookup;
import com.kjh.auth.account.adapter.out.mysql.PendingProfileCompletion;
import com.kjh.auth.signup.adapter.out.http.GatewayMemberProfileAdapter;
import com.kjh.auth.account.adapter.out.mysql.LoginCredentialRepository;
import com.kjh.auth.account.adapter.out.mysql.AccountRepository;
import com.kjh.auth.login.adapter.out.redis.RedisSessionStoreAdapter;
import com.kjh.auth.login.application.port.out.SessionStorePort;
import com.kjh.auth.login.application.service.SessionService;
import com.kjh.auth.login.application.port.in.LoginUseCase;
import com.kjh.auth.login.application.port.out.AccessTokenIssuer;
import com.kjh.auth.login.application.service.LoginCredentialVerifier;
import com.kjh.auth.login.application.service.LoginFinalization;
import com.kjh.auth.login.application.service.LoginService;
import com.kjh.auth.login.application.service.RefreshTokenGenerator;
import io.lettuce.core.RedisClient;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;

import java.time.Clock;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "auth.login.jwt.enabled", havingValue = "true")
class LoginConfig {
    @Bean
    SessionStorePort sessionStore(@Qualifier("refreshTokenRedisClient") RedisClient redis) {
        return new RedisSessionStoreAdapter(redis);
    }

    @Bean
    SessionService sessionService(SessionStorePort sessions) {
        return new SessionService(sessions);
    }

    @Bean
    LoginUseCase loginUseCase(AccountRepository accounts, PlatformTransactionManager transactions,
            LoginCredentialRepository loginCredentials, AccessTokenIssuer accessTokens,
            GatewayMemberProfileAdapter memberProfiles,
            SessionStorePort sessions) {
        var passwordHash = new Argon2PasswordHashAdapter();
        var credentials = new LoginCredentialVerifier(new MysqlLoginCredentialLookup(loginCredentials), passwordHash,
                passwordHash, new PendingProfileCompletion(accounts, memberProfiles, transactions));
        var finalization = new LoginFinalization(new MysqlLoginCredentialCommit(accounts, loginCredentials, transactions),
                sessions);
        return new LoginService(credentials, accessTokens, finalization, new RefreshTokenGenerator(Clock.systemUTC()));
    }
}
