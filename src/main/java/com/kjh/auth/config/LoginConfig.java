package com.kjh.auth.config;

import com.kjh.auth.common.adapter.out.crypto.Argon2PasswordHashAdapter;
import com.kjh.auth.account.adapter.out.mysql.MysqlLoginCredentialCommit;
import com.kjh.auth.account.adapter.out.mysql.MysqlLoginCredentialLookup;
import com.kjh.auth.account.adapter.out.mysql.PendingProfileCompletion;
import com.kjh.auth.account.domain.LoginId;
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
import com.kjh.auth.account.adapter.out.mysql.MysqlSocialAccountStore;
import com.kjh.auth.account.adapter.out.mysql.SocialAuthRepository;
import com.kjh.auth.account.adapter.out.mysql.UserProfileRepository;
import com.kjh.auth.login.adapter.out.http.OAuthSocialIdentityAdapter;
import com.kjh.auth.login.application.port.in.SocialLoginUseCase;
import com.kjh.auth.login.application.service.SocialLoginService;
import com.kjh.auth.signup.application.service.MemberProfileSetupService;
import io.lettuce.core.RedisClient;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "auth.login.jwt.enabled", havingValue = "true")
class LoginConfig {
    @Bean
    SessionStorePort sessionStore(@Qualifier("refreshTokenRedisClient") RedisClient redis,
            LoginCredentialRepository credentials,
            @Value("${auth.login.demo.login-id:}") String demoLoginId,
            @Value("${auth.login.demo.expires-at:}") String demoExpiresAt) {
        if (demoLoginId.isBlank() && demoExpiresAt.isBlank()) {
            return new RedisSessionStoreAdapter(redis);
        }
        if (demoLoginId.isBlank() || demoExpiresAt.isBlank()) {
            throw new IllegalArgumentException("Demo login ID and expiration must be configured together");
        }
        var expiresAt = Instant.parse(demoExpiresAt);
        if (!expiresAt.isAfter(Instant.now())) {
            return new RedisSessionStoreAdapter(redis);
        }
        var account = new MysqlLoginCredentialLookup(credentials).findByLoginId(new LoginId(demoLoginId))
                .filter(credential -> credential.eligible())
                .orElseThrow(() -> new IllegalArgumentException("Demo login requires an active account"));
        return new RedisSessionStoreAdapter(redis, account.accountUuid(), expiresAt);
    }

    @Bean
    SessionService sessionService(SessionStorePort sessions, AccessTokenIssuer accessTokens) {
        return new SessionService(sessions, accessTokens, new RefreshTokenGenerator(Clock.systemUTC()));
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

    @Bean
    SocialLoginUseCase socialLoginUseCase(AccountRepository accounts, UserProfileRepository profiles,
            SocialAuthRepository socialAuths, PlatformTransactionManager transactions,
            AccessTokenIssuer accessTokens, SessionStorePort sessions, MemberProfileSetupService memberProfiles,
            @Value("${auth.login.social.kakao-app-id:}") String kakaoAppId,
            @Value("${auth.login.social.google-client-id:}") String googleClientId) {
        var identities = new OAuthSocialIdentityAdapter(providerClient("https://kapi.kakao.com"),
                providerClient("https://oauth2.googleapis.com"), kakaoAppId.trim(), googleClientId.trim());
        return new SocialLoginService(identities,
                new MysqlSocialAccountStore(accounts, socialAuths, profiles, transactions), memberProfiles,
                accessTokens, sessions, new RefreshTokenGenerator(Clock.systemUTC()));
    }

    private static RestClient providerClient(String origin) {
        var http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2))
                .followRedirects(HttpClient.Redirect.NEVER).build();
        var factory = new JdkClientHttpRequestFactory(http);
        factory.setReadTimeout(Duration.ofSeconds(3));
        return RestClient.builder().requestFactory(factory).baseUrl(origin).build();
    }
}
