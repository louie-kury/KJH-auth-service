package com.kjh.auth.withdrawal.adapter.out.http;

import static org.junit.jupiter.api.Assertions.*;

import com.kjh.auth.signup.adapter.out.http.GatewayMemberProfileAdapter;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;
import org.springframework.http.client.JdkClientHttpRequestFactory;

class MemberWithdrawalHttpTest {
    @Test
    void only204AcknowledgesCleanupAndRetryUsesSameUuidAndServiceAuthentication() throws Exception {
        var status = new AtomicInteger(204);
        var requests = new AtomicInteger();
        UUID account = UUID.randomUUID();
        String key = "synthetic-member-withdrawal-test-key";
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            assertEquals("DELETE", exchange.getRequestMethod());
            assertEquals("/member-service/api/internal/profiles/" + account, exchange.getRequestURI().getPath());
            assertEquals(key, exchange.getRequestHeaders().getFirst("X-Auth-Service-Key"));
            requests.incrementAndGet();
            exchange.sendResponseHeaders(status.get(), -1);
            exchange.close();
        });
        server.start();
        try {
            var factory = new JdkClientHttpRequestFactory(java.net.http.HttpClient.newBuilder()
                    .followRedirects(java.net.http.HttpClient.Redirect.NEVER).build());
            var rest = RestClient.builder().requestFactory(factory)
                    .baseUrl("http://127.0.0.1:" + server.getAddress().getPort()).build();
            var adapter = new GatewayMemberProfileAdapter(rest, key, true);
            for (int code : new int[]{200, 202, 204, 404, 409, 503, 204}) {
                status.set(code);
                assertEquals(code == 204, adapter.withdrawProfile(account));
            }
            assertEquals(7, requests.get());
            assertFalse(new GatewayMemberProfileAdapter(rest, key, false).withdrawProfile(account));
            assertEquals(7, requests.get());
        } finally {
            server.stop(0);
        }
    }
}
