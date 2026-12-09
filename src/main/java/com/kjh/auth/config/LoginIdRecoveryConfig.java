package com.kjh.auth.config;

import com.kjh.auth.account.adapter.out.mysql.LoginCredentialRepository;
import com.kjh.auth.account.adapter.out.mysql.MysqlRecoveryAccountLookup;
import com.kjh.auth.recovery.adapter.out.email.BrevoLoginIdEmailSender;
import com.kjh.auth.recovery.adapter.out.redis.RedisRecoveryRequestLimiter;
import com.kjh.auth.recovery.application.service.LoginIdRecoveryService;
import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration(proxyBeanMethods = false)
class LoginIdRecoveryConfig {
    @Bean
    LoginIdRecoveryService loginIdRecoveryService(LoginCredentialRepository credentials, StringRedisTemplate redis,
            @Value("${auth.signup.email.from}") String from,
            @Value("${auth.signup.email.brevo-api-key}") String apiKey) {
        HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
        var requests = new JdkClientHttpRequestFactory(http);
        requests.setReadTimeout(Duration.ofSeconds(5));
        RestClient client = RestClient.builder().baseUrl("https://api.brevo.com").requestFactory(requests).build();
        return new LoginIdRecoveryService(new MysqlRecoveryAccountLookup(credentials),
                new BrevoLoginIdEmailSender(client, from, apiKey), new RedisRecoveryRequestLimiter(redis));
    }
}
