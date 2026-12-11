package com.kjh.auth.login.adapter.out.http;

import static org.junit.jupiter.api.Assertions.*;

import com.kjh.auth.login.application.port.out.SocialIdentityPort;
import com.kjh.auth.login.domain.SocialProvider;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

class OAuthSocialIdentityAdapterTest {
    private final Map<String, Response> responses = new ConcurrentHashMap<>();
    private HttpServer server;
    private OAuthSocialIdentityAdapter adapter;

    record Response(int status, String body) {}

    @BeforeEach
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            String authorization = exchange.getRequestHeaders().getFirst("Authorization");
            String query = exchange.getRequestURI().getRawQuery();
            String token = authorization != null ? authorization.substring(7)
                    : query.substring(query.indexOf('=') + 1);
            Response response = responses.getOrDefault(exchange.getRequestURI().getPath() + " " + token,
                    new Response(401, "{}"));
            byte[] body = response.body().getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(response.status(), body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        var rest = RestClient.builder().requestFactory(new JdkClientHttpRequestFactory(HttpClient.newHttpClient()))
                .baseUrl("http://127.0.0.1:" + server.getAddress().getPort()).build();
        adapter = new OAuthSocialIdentityAdapter(rest, rest, "1234", "google-client");
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    @Test
    void kakaoTokenForThisAppReturnsVerifiedEmail() {
        responses.put("/v1/user/access_token_info kakao", new Response(200, "{\"id\":42,\"app_id\":1234}"));
        responses.put("/v2/user/me kakao", new Response(200, """
                {"id":42,"kakao_account":{"email":"a@example.com","is_email_valid":true,"is_email_verified":true}}
                """));
        var identity = adapter.verify(SocialProvider.KAKAO, "kakao").orElseThrow();
        assertEquals("42", identity.providerId());
        assertEquals("a@example.com", identity.verifiedEmail());
    }

    @Test
    void kakaoUnverifiedEmailIsDropped() {
        responses.put("/v1/user/access_token_info kakao", new Response(200, "{\"id\":42,\"app_id\":1234}"));
        responses.put("/v2/user/me kakao", new Response(200, """
                {"id":42,"kakao_account":{"email":"a@example.com","is_email_valid":true,"is_email_verified":false}}
                """));
        assertNull(adapter.verify(SocialProvider.KAKAO, "kakao").orElseThrow().verifiedEmail());
    }

    @Test
    void kakaoTokenIssuedToAnotherAppIsRejected() {
        responses.put("/v1/user/access_token_info other", new Response(200, "{\"id\":42,\"app_id\":9999}"));
        responses.put("/v2/user/me other", new Response(200, "{\"id\":42}"));
        assertTrue(adapter.verify(SocialProvider.KAKAO, "other").isEmpty());
    }

    @Test
    void googleTokenChecksAudienceAndEmailVerification() {
        responses.put("/tokeninfo google", new Response(200,
                "{\"sub\":\"g-1\",\"aud\":\"google-client\",\"email\":\"b@example.com\",\"email_verified\":\"true\"}"));
        responses.put("/tokeninfo other", new Response(200,
                "{\"sub\":\"g-1\",\"aud\":\"other-client\",\"email\":\"b@example.com\",\"email_verified\":\"true\"}"));
        var identity = adapter.verify(SocialProvider.GOOGLE, "google").orElseThrow();
        assertEquals("g-1", identity.providerId());
        assertEquals("b@example.com", identity.verifiedEmail());
        assertTrue(adapter.verify(SocialProvider.GOOGLE, "other").isEmpty());
    }

    @Test
    void invalidTokenIsRejectedButProviderOutageIsUnavailable() {
        assertTrue(adapter.verify(SocialProvider.GOOGLE, "expired").isEmpty());
        responses.put("/tokeninfo down", new Response(503, "{}"));
        assertThrows(SocialIdentityPort.UnavailableException.class,
                () -> adapter.verify(SocialProvider.GOOGLE, "down"));
    }
}
