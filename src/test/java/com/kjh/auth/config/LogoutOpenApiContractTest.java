package com.kjh.auth.config;

import static org.junit.jupiter.api.Assertions.*;

import com.kjh.auth.common.adapter.in.web.GlobalExceptionHandler;
import com.kjh.auth.login.adapter.in.web.LogoutController;
import com.kjh.auth.login.adapter.in.web.SessionCallerFilter;
import com.kjh.auth.login.application.port.in.LogoutUseCase;
import com.kjh.auth.login.application.port.out.SessionStorePort;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.web.server.context.WebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import tools.jackson.databind.ObjectMapper;

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class LogoutOpenApiContractTest {
    private static final String KEY = "synthetic-contract-test-key-0000000000";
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
    @CsvSource({"200,success", "400,fieldValidation", "400,invalidJson", "403,untrustedCaller",
            "413,bodyTooLarge", "415,unsupportedMediaType", "503,serviceUnavailable", "500,internalServerError"})
    void documentedExamplesMatchActualHttpResponses(int status, String example) throws Exception {
        String token = (status == 503 ? "B" : status == 500 ? "C" : "A") + "A".repeat(42);
        String body = status == 400 ? (example.equals("invalidJson") ? "{" : "{}")
                : status == 413 ? " ".repeat(16385) : "{\"refreshToken\":\"" + token + "\"}";
        var request = HttpRequest.newBuilder(base.resolve("/api/auth/logout"))
                .header("Content-Type", status == 415 ? "text/plain" : "application/json");
        if (status != 403) {
            request.header("X-Auth-Internal-Key", KEY);
        }
        var actual = client.send(request.POST(HttpRequest.BodyPublishers.ofString(body)).build(),
                HttpResponse.BodyHandlers.ofString());
        assertEquals(status, actual.statusCode());
        assertEquals("no-store", actual.headers().firstValue("Cache-Control").orElseThrow());
        var response = response(document, status);
        var headers = object(response.get("headers"));
        assertEquals("no-store", object(object(headers.get("Cache-Control")).get("schema")).get("example"));
        var media = object(object(response.get("content")).get("application/json"));
        Object expected = object(object(media.get("examples")).get(example)).get("value");
        assertEquals(expected, json.readValue(actual.body(), Map.class));
    }

    @Test
    void successSchemaHasInteger200AndNullDataAndErrorsHaveOptionalDetails() {
        assertSchema(document);
        var errors = object(object(object(document.get("components")).get("schemas")).get("ErrorResponse"));
        assertFalse(assertInstanceOf(List.class, errors.get("required")).contains("details"));
    }

    @Test
    void disabledFeatureStillPublishesSameContractWithoutChangingSharedEmptySuccess() throws Exception {
        try (var disabled = application(false)) {
            Map<?, ?> disabledDocument = readDocument(address(disabled));
            assertSchema(disabledDocument);
            for (int status : new int[]{200, 400, 403, 413, 415, 503, 500}) {
                assertEquals(response(document, status), response(disabledDocument, status));
            }
        }
        var shared = com.kjh.auth.common.adapter.in.web.dto.AuthApiSchemas.EmptySuccess.class;
        var annotation = shared.getDeclaredField("code")
                .getAnnotation(io.swagger.v3.oas.annotations.media.Schema.class);
        assertArrayEquals(new String[]{"200", "202"}, annotation.allowableValues());
    }

    private void assertSchema(Map<?, ?> spec) {
        var operation = object(object(object(spec.get("paths")).get("/api/auth/logout")).get("post"));
        var responses = object(operation.get("responses"));
        assertEquals(Set.of("200", "400", "403", "413", "415", "503", "500"), responses.keySet());
        var schema = object(object(object(response(spec, 200).get("content")).get("application/json")).get("schema"));
        assertEquals("#/components/schemas/LogoutSuccess", schema.get("$ref"));
        var success = object(object(object(spec.get("components")).get("schemas")).get("LogoutSuccess"));
        assertEquals(List.of("code", "data"), success.get("required"));
        var fields = object(success.get("properties"));
        var code = object(fields.get("code"));
        assertEquals("integer", code.get("type"));
        assertEquals(200, code.get("const"));
        assertFalse(code.containsKey("enum"));
        assertEquals("null", object(fields.get("data")).get("type"));
    }

    private Map<?, ?> readDocument(URI address) throws Exception {
        var response = client.send(HttpRequest.newBuilder(address.resolve("/v3/api-docs")).GET().build(),
                HttpResponse.BodyHandlers.ofString());
        assertEquals(200, response.statusCode());
        return json.readValue(response.body(), Map.class);
    }

    private static Map<?, ?> response(Map<?, ?> spec, int status) {
        var operation = object(object(object(spec.get("paths")).get("/api/auth/logout")).get("post"));
        return object(object(operation.get("responses")).get(Integer.toString(status)));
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
        return app.run("--spring.config.location=optional:classpath:logout-contract-does-not-exist.properties",
                "--server.port=0", "--auth.login.jwt.enabled=" + enabled, "--AUTH_SESSION_INTERNAL_KEY=" + KEY,
                "--eureka.client.enabled=false", "--spring.cloud.discovery.enabled=false",
                "--spring.main.banner-mode=off", "--logging.level.root=ERROR");
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration(excludeName = "org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration")
    @Import({LogoutController.class, SessionCallerFilter.class, GlobalExceptionHandler.class, OpenApiConfig.class})
    static class ContractApplication {
        @Bean
        LogoutUseCase logout() {
            return token -> {
                if (token.startsWith("B")) {
                    throw new SessionStorePort.UnavailableException();
                }
                if (token.startsWith("C")) {
                    throw new IllegalStateException("Synthetic contract test failure");
                }
            };
        }
    }
}
