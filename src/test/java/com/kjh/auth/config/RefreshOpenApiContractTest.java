package com.kjh.auth.config;

import static org.junit.jupiter.api.Assertions.*;

import com.kjh.auth.common.adapter.in.web.GlobalExceptionHandler;
import com.kjh.auth.login.adapter.in.web.RefreshController;
import com.kjh.auth.login.adapter.in.web.SessionCallerFilter;
import com.kjh.auth.login.application.exception.SessionInactiveException;
import com.kjh.auth.login.application.port.in.RefreshUseCase;
import com.kjh.auth.login.application.port.in.dto.RefreshResult;
import com.kjh.auth.login.domain.SessionStatus;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.web.server.context.WebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import tools.jackson.databind.ObjectMapper;

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class RefreshOpenApiContractTest {
    private static final String KEY = "synthetic-contract-test-key-0000000000";
    private static final String PATH = "/api/auth/refresh";
    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient client = HttpClient.newHttpClient();
    private ConfigurableApplicationContext context;
    private URI base;
    private Map<?, ?> document;

    @BeforeAll
    void start() throws Exception {
        context = application(true);
        base = address(context);
        document = readDocument(base);
    }

    @AfterAll
    void stop() {
        if (context != null) {
            context.close();
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {200, 400, 401})
    void documentedExamplesMatchActualHttpResponses(int status) throws Exception {
        // "A" tokens succeed and "D" tokens hit reuse detection in the stub use case below.
        String token = (status == 401 ? "D" : "A") + "A".repeat(42);
        var request = HttpRequest.newBuilder(base.resolve(PATH)).header("Content-Type", "application/json");
        if (status != 400) {
            request.header("Idempotency-Key", UUID.randomUUID().toString());
        }
        var actual = client.send(request.POST(HttpRequest.BodyPublishers.ofString(
                "{\"refreshToken\":\"" + token + "\"}")).build(), HttpResponse.BodyHandlers.ofString());
        assertEquals(status, actual.statusCode());
        assertEquals("no-store", actual.headers().firstValue("Cache-Control").orElseThrow());
        assertEquals(example(response(document, status)), json.readValue(actual.body(), Map.class));
    }

    @Test
    void operationRequiresIdempotencyKeyAndDocumentsEveryResponseAsNoStore() {
        var operation = operation(document);
        assertFalse(operation.containsKey("security"));
        var parameter = object(assertInstanceOf(List.class, operation.get("parameters")).get(0));
        assertEquals("Idempotency-Key", parameter.get("name"));
        assertEquals("header", parameter.get("in"));
        assertEquals(true, parameter.get("required"));
        var responses = object(operation.get("responses"));
        assertEquals(Set.of("200", "400", "401", "413", "415", "503"), responses.keySet());
        for (Object response : responses.values()) {
            assertTrue(object(object(response).get("headers")).containsKey("Cache-Control"));
        }
    }

    @Test
    void disabledFeatureStillPublishesSameOperation() throws Exception {
        try (var disabled = application(false)) {
            assertEquals(operation(document), operation(readDocument(address(disabled))));
        }
    }

    private Map<?, ?> readDocument(URI address) throws Exception {
        var response = client.send(HttpRequest.newBuilder(address.resolve("/v3/api-docs")).GET().build(),
                HttpResponse.BodyHandlers.ofString());
        assertEquals(200, response.statusCode());
        return json.readValue(response.body(), Map.class);
    }

    private static Map<?, ?> operation(Map<?, ?> spec) {
        return object(object(object(spec.get("paths")).get(PATH)).get("post"));
    }

    private static Map<?, ?> response(Map<?, ?> spec, int status) {
        return object(object(operation(spec).get("responses")).get(Integer.toString(status)));
    }

    private static Object example(Map<?, ?> response) {
        var media = object(object(response.get("content")).get("application/json"));
        if (media.containsKey("example")) {
            return media.get("example");
        }
        var examples = object(media.get("examples"));
        assertEquals(1, examples.size());
        return object(examples.values().iterator().next()).get("value");
    }

    private static Map<?, ?> object(Object value) {
        return assertInstanceOf(Map.class, value);
    }

    private static URI address(ConfigurableApplicationContext context) {
        int port = ((WebServerApplicationContext) context).getWebServer().getPort();
        return URI.create("http://127.0.0.1:" + port);
    }

    private static ConfigurableApplicationContext application(boolean enabled) {
        var app = new SpringApplication(ContractApplication.class);
        app.setLogStartupInfo(false);
        return app.run("--spring.config.location=optional:classpath:refresh-contract-does-not-exist.properties",
                "--server.port=0", "--auth.login.jwt.enabled=" + enabled, "--AUTH_SESSION_INTERNAL_KEY=" + KEY,
                "--eureka.client.enabled=false", "--spring.cloud.discovery.enabled=false",
                "--spring.main.banner-mode=off", "--logging.level.root=ERROR");
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration(excludeName = "org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration")
    @Import({RefreshController.class, SessionCallerFilter.class, GlobalExceptionHandler.class, OpenApiConfig.class})
    static class ContractApplication {
        @Bean
        RefreshUseCase refresh() {
            return (token, key) -> {
                if (token.startsWith("D")) {
                    throw new SessionInactiveException(SessionStatus.SESSION_COMPROMISED);
                }
                // Same values as the documented 200 example so the whole body can be compared.
                return new RefreshResult("example-access-token", "example-refresh-token",
                        UUID.fromString("dd8df758-9b4f-45d1-a2ac-044ed9e563df"),
                        Instant.parse("2026-12-10T00:00:00Z"), Instant.parse("2026-12-16T00:00:00Z"));
            };
        }
    }
}
