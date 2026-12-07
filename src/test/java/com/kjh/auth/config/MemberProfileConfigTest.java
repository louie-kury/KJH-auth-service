package com.kjh.auth.config;

import com.kjh.auth.account.domain.Nickname;
import com.kjh.auth.signup.application.exception.NicknameLookupUnavailableException;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.net.InetSocketAddress;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MemberProfileConfigTest {
    private static final String KEY = "local-test-dedicated-auth-service-key";
    private final MemberProfileConfig config = new MemberProfileConfig();

    @ParameterizedTest
    @ValueSource(strings = {"http://gateway.example.test", "https://gateway.example.test/path",
            "https://user:pass@gateway.example.test", "https://gateway.example.test?key=x",
            "https://gateway.example.test#fragment", "file:///tmp/gateway"})
    void rejectsUnprotectedOrAmbiguousGatewayOrigins(String url) {
        assertThatThrownBy(() -> config.memberProfileGateway(url, KEY, false)).isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"short", "local-test-key with-a-space-1234567890",
            "local-test-key,with-a-comma-1234567890", "한글을포함하는서비스전용키입니다12345678901234567890"})
    void rejectsMalformedServiceKeys(String key) {
        assertThatThrownBy(() -> config.memberProfileGateway("https://gateway.example.test", key, false))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void acceptsDeploymentHttpsLocalHttpAndUnconfiguredStartup() {
        assertThat(config.memberProfileGateway("https://gateway.example.test", KEY, false)).isNotNull();
        assertThat(config.memberProfileGateway("http://127.0.0.1:18080", KEY, false)).isNotNull();
        assertThat(config.memberProfileGateway("", "", false)).isNotNull();
    }
    @Test
    void internalHttpRequiresExplicitOptIn() {
        assertThatThrownBy(() -> config.memberProfileGateway("http://gateway:8080", KEY, false))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(config.memberProfileGateway("http://gateway:8080", KEY, true)).isNotNull();
        assertThat(config.memberProfileGateway("https://gateway.example.test", KEY, true)).isNotNull();
        assertThat(config.memberProfileGateway("http://localhost:8080", KEY, false)).isNotNull();
        assertThat(config.memberProfileGateway("http://[::1]:8080", KEY, false)).isNotNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"http://gateway:8080/path", "http://user:pass@gateway:8080",
            "http://gateway:8080?key=x", "http://gateway:8080#fragment", "http:///gateway",
            "//gateway:8080", "ftp://gateway:8080", "http://gateway:invalid"})
    void internalHttpStillRejectsAmbiguousOrUnsupportedOrigins(String url) {
        assertThatThrownBy(() -> config.memberProfileGateway(url, KEY, true))
                .isInstanceOf(IllegalArgumentException.class);
    }
    @Test
    void configuredHttpClientDoesNotFollowRedirectsOrForwardTheServiceKey() throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var redirected = new AtomicInteger();
        var credential = new AtomicReference<String>();
        server.createContext("/member-service/api/internal/nicknames/availability", exchange -> {
            credential.set(exchange.getRequestHeaders().getFirst("X-Auth-Service-Key"));
            exchange.getResponseHeaders().set("Location", "/redirected");
            exchange.sendResponseHeaders(302, -1);
            exchange.close();
        });
        server.createContext("/redirected", exchange -> {
            redirected.incrementAndGet();
            exchange.sendResponseHeaders(204, -1);
            exchange.close();
        });
        server.start();
        try {
            var gateway = config.memberProfileGateway("http://127.0.0.1:" + server.getAddress().getPort(), KEY, true);
            assertThatThrownBy(() -> gateway.exists(new Nickname("Hello")))
                    .isInstanceOf(NicknameLookupUnavailableException.class);
            assertThat(credential.get()).isEqualTo(KEY);
            assertThat(redirected.get()).isZero();
        } finally {
            server.stop(0);
        }
    }
}
