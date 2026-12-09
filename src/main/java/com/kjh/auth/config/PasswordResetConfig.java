package com.kjh.auth.config;

import com.kjh.auth.account.adapter.out.mysql.LoginCredentialRepository;
import com.kjh.auth.account.adapter.out.mysql.MysqlPasswordResetAccountLookup;
import com.kjh.auth.account.adapter.out.mysql.MysqlPasswordResetCommitAdapter;
import com.kjh.auth.account.adapter.out.mysql.AccountRepository;
import com.kjh.auth.common.adapter.out.crypto.Argon2PasswordHashAdapter;
import com.kjh.auth.login.application.port.out.SessionStorePort;
import com.kjh.auth.recovery.application.exception.PasswordResetException;
import com.kjh.auth.recovery.application.exception.PasswordResetException.Error;
import com.kjh.auth.recovery.application.port.out.PasswordResetCommitPort;
import com.kjh.auth.recovery.adapter.out.email.BrevoPasswordResetEmailSender;
import com.kjh.auth.recovery.adapter.out.redis.RedisPasswordResetCodeStore;
import com.kjh.auth.recovery.adapter.out.redis.RedisRecoveryRequestLimiter;
import com.kjh.auth.recovery.application.service.PasswordResetSecrets;
import com.kjh.auth.recovery.application.service.PasswordResetService;
import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.transaction.PlatformTransactionManager;

@Configuration(proxyBeanMethods = false)
class PasswordResetConfig {
    @Bean
    PasswordResetCommitPort passwordResetCommit(AccountRepository accounts, LoginCredentialRepository credentials,
            PlatformTransactionManager transactions, ObjectProvider<SessionStorePort> sessions) {
        return (grant, passwordHash) -> {
            SessionStorePort available = sessions.getIfAvailable();
            if (available == null) {
                throw new PasswordResetException(Error.SERVICE_UNAVAILABLE);
            }
            new MysqlPasswordResetCommitAdapter(accounts, credentials, available, transactions)
                    .reset(grant, passwordHash);
        };
    }

    @Bean
    PasswordResetService passwordResetService(LoginCredentialRepository credentials, StringRedisTemplate redis,
            PasswordResetCommitPort commits,
            @Value("${auth.signup.email.from}") String from,
            @Value("${auth.signup.email.brevo-api-key}") String apiKey,
            @Value("${auth.signup.email.hmac-key}") String hmacKey) {
        HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
        var requests = new JdkClientHttpRequestFactory(http);
        requests.setReadTimeout(Duration.ofSeconds(5));
        RestClient client = RestClient.builder().baseUrl("https://api.brevo.com").requestFactory(requests).build();
        return new PasswordResetService(new MysqlPasswordResetAccountLookup(credentials),
                new RedisPasswordResetCodeStore(redis), new BrevoPasswordResetEmailSender(client, from, apiKey),
                new RedisRecoveryRequestLimiter(redis, "auth:recovery:password-reset:"),
                new PasswordResetSecrets(hmacKey), commits, new Argon2PasswordHashAdapter());
    }
}
