package com.kjh.auth.signup.adapter.out.http;

import static org.junit.jupiter.api.Assertions.*;

import com.kjh.auth.account.domain.ProfileSetupStatus;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

class MemberProfileCreateHttpTest {
    @Test
    void createSendsLoginIdForPasswordAccountsAndExplicitNullForSocialAccounts() throws Exception {
        UUID account = UUID.randomUUID();
        String key = "synthetic-member-create-test-key";
        List<String> bodies = new CopyOnWriteArrayList<>();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            assertEquals("POST", exchange.getRequestMethod());
            assertEquals("/member-service/api/internal/profiles/" + account, exchange.getRequestURI().getPath());
            assertEquals(key, exchange.getRequestHeaders().getFirst("X-Auth-Service-Key"));
            bodies.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            exchange.sendResponseHeaders(201, -1);
            exchange.close();
        });
        server.start();
        try {
            var factory = new JdkClientHttpRequestFactory(java.net.http.HttpClient.newBuilder()
                    .followRedirects(java.net.http.HttpClient.Redirect.NEVER).build());
            var rest = RestClient.builder().requestFactory(factory)
                    .baseUrl("http://127.0.0.1:" + server.getAddress().getPort()).build();
            var adapter = new GatewayMemberProfileAdapter(rest, key, true);

            assertEquals(ProfileSetupStatus.COMPLETED, adapter.create(account.toString(), "초코보호자", "caregiver01"));
            assertEquals(ProfileSetupStatus.COMPLETED, adapter.create(account.toString(), "초코보호자", null));

            assertEquals(List.of("{\"nickname\":\"초코보호자\",\"loginId\":\"caregiver01\"}",
                    "{\"nickname\":\"초코보호자\",\"loginId\":null}"), bodies);
        } finally {
            server.stop(0);
        }
    }

    @ParameterizedTest
    @CsvSource({"409, REJECTED", "400, REJECTED", "401, PENDING", "404, PENDING", "429, PENDING", "503, PENDING"})
    void createSeparatesDefiniteRejectionFromUncertainFailure(int status, ProfileSetupStatus expected)
            throws Exception {
        UUID account = UUID.randomUUID();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            exchange.getRequestBody().readAllBytes();
            if ("GET".equals(exchange.getRequestMethod())) {
                exchange.sendResponseHeaders(404, -1);
            } else {
                byte[] body = "{\"code\":409,\"errorCode\":\"HANDLE_ALREADY_EXISTS\"}".getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(status, body.length);
                exchange.getResponseBody().write(body);
            }
            exchange.close();
        });
        server.start();
        try {
            var rest = RestClient.builder().requestFactory(new JdkClientHttpRequestFactory())
                    .baseUrl("http://127.0.0.1:" + server.getAddress().getPort()).build();
            var adapter = new GatewayMemberProfileAdapter(rest, "synthetic-member-create-test-key", true);

            assertEquals(expected, adapter.create(account.toString(), "초코보호자", "caregiver01"));
        } finally {
            server.stop(0);
        }
    }

    @Test
    void createTreatsMemberJsonBodyAsCompleted() throws Exception {
        UUID account = UUID.randomUUID();
        byte[] body = """
                {"code":201,"data":{"accountId":"%s","handle":"caregiver01","nickname":"초코보호자","statusMessage":null,"profileMedia":null}}
                """.formatted(account).getBytes(StandardCharsets.UTF_8);
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(201, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        try {
            var factory = new JdkClientHttpRequestFactory(java.net.http.HttpClient.newBuilder()
                    .followRedirects(java.net.http.HttpClient.Redirect.NEVER).build());
            var rest = RestClient.builder().requestFactory(factory)
                    .baseUrl("http://127.0.0.1:" + server.getAddress().getPort()).build();
            var adapter = new GatewayMemberProfileAdapter(rest, "synthetic-member-create-test-key", true);
            assertEquals(ProfileSetupStatus.COMPLETED, adapter.create(account.toString(), "초코보호자", "caregiver01"));
        } finally {
            server.stop(0);
        }
    }
}
