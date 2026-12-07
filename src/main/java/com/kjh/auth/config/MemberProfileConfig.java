package com.kjh.auth.config;

import com.kjh.auth.account.adapter.out.mysql.AccountRepository;
import com.kjh.auth.account.adapter.out.mysql.LoginCredentialRepository;
import com.kjh.auth.account.adapter.out.mysql.ProfileSetupStoreAdapter;
import com.kjh.auth.account.adapter.out.mysql.UserProfileRepository;
import com.kjh.auth.common.adapter.out.crypto.Argon2PasswordHashAdapter;
import com.kjh.auth.signup.adapter.out.http.GatewayMemberProfileAdapter;
import com.kjh.auth.signup.application.port.out.ProfileSetupStore;
import com.kjh.auth.signup.application.service.MemberProfileSetupService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.web.client.RestClient;

import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;

@Configuration(proxyBeanMethods = false)
@EnableScheduling
class MemberProfileConfig {
    @Bean
    GatewayMemberProfileAdapter memberProfileGateway(
            @Value("${auth.member.gateway-url:}") String url,
            @Value("${auth.member.service-key:}") String key,
            @Value("${auth.member.allow-internal-http:false}") boolean allowInternalHttp) {
        boolean invalidKey = key.length() < 32
                || key.chars().anyMatch(value -> value < 33 || value > 126 || value == ',');
        if (!key.isEmpty() && invalidKey) {
            throw new IllegalArgumentException("Configure a dedicated printable ASCII Auth service key (32+ bytes)");
        }
        if (!url.isEmpty()) {
            URI uri = URI.create(url);
            boolean localHttp = "http".equals(uri.getScheme())
                    && ("localhost".equals(uri.getHost()) || "127.0.0.1".equals(uri.getHost())
                            || "[::1]".equals(uri.getHost()));
            boolean internalHttp = allowInternalHttp && "http".equals(uri.getScheme());
            if ((!"https".equals(uri.getScheme()) && !localHttp && !internalHttp) || uri.getHost() == null
                    || uri.getUserInfo() != null || uri.getQuery() != null || uri.getFragment() != null
                    || !(uri.getPath().isEmpty() || "/".equals(uri.getPath()))) {
                throw new IllegalArgumentException(
                        "Use an HTTPS origin, loopback HTTP, or explicitly enable the configured internal HTTP origin");
            }
        }
        var http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(1))
                .followRedirects(HttpClient.Redirect.NEVER).build();
        var factory = new JdkClientHttpRequestFactory(http);
        factory.setReadTimeout(Duration.ofSeconds(2));
        RestClient client = RestClient.builder().requestFactory(factory)
                .baseUrl(url.isEmpty() ? "http://127.0.0.1" : url).build();
        return new GatewayMemberProfileAdapter(client, key, !url.isEmpty() && !key.isEmpty());
    }

    @Bean
    ProfileSetupStore profileSetupStore(AccountRepository accounts, LoginCredentialRepository credentials,
            UserProfileRepository profiles, org.springframework.transaction.PlatformTransactionManager manager) {
        return new ProfileSetupStoreAdapter(accounts, credentials, profiles, manager);
    }

    @Bean
    MemberProfileSetupService memberProfileSetupService(ProfileSetupStore store, GatewayMemberProfileAdapter gateway) {
        return new MemberProfileSetupService(store, gateway, new Argon2PasswordHashAdapter());
    }
}
