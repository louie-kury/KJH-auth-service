package com.kjh.auth.config;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.kjh.auth.common.adapter.in.web.GlobalExceptionHandler;
import com.kjh.auth.recovery.adapter.in.web.PasswordResetController;
import com.kjh.auth.recovery.application.port.in.PasswordResetUseCase;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.web.server.context.WebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import tools.jackson.databind.ObjectMapper;

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class PasswordResetOpenApiContractTest {
    private final HttpClient client = HttpClient.newHttpClient();
    private final ObjectMapper json = new ObjectMapper();
    private ConfigurableApplicationContext context;
    private URI base;

    @BeforeAll
    void start() {
        var app = new SpringApplication(ContractApplication.class);
        app.setLogStartupInfo(false);
        context = app.run("--spring.config.location=optional:classpath:reset-contract-does-not-exist.properties",
                "--server.port=0", "--eureka.client.enabled=false", "--spring.cloud.discovery.enabled=false",
                "--spring.main.banner-mode=off", "--logging.level.root=ERROR");
        base = URI.create("http://127.0.0.1:" + ((WebServerApplicationContext) context).getWebServer().getPort());
    }

    @AfterAll
    void stop() {
        if (context != null) {
            context.close();
        }
    }

    @Test
    void documentsThreeOperationsAndRequiredFields() throws Exception {
        var response = client.send(HttpRequest.newBuilder(base.resolve("/v3/api-docs")).GET().build(),
                HttpResponse.BodyHandlers.ofString());
        assertEquals(200, response.statusCode());
        Map<?, ?> document = json.readValue(response.body(), Map.class);
        Map<?, ?> paths = object(document.get("paths"));
        for (String endpoint : new String[]{"code", "verify", "confirm"}) {
            var operation = object(object(paths.get("/api/auth/password-reset/" + endpoint)).get("post"));
            var request = object(operation.get("requestBody"));
            assertEquals(true, request.get("required"));
            var media = object(object(request.get("content")).get("application/json"));
            String ref = (String) object(media.get("schema")).get("$ref");
            var schemas = object(object(document.get("components")).get("schemas"));
            var schema = object(schemas.get(ref.substring(ref.lastIndexOf('/') + 1)));
            java.util.List<?> required = assertInstanceOf(java.util.List.class, schema.get("required"));
            if (endpoint.equals("confirm")) {
                assertTrue(required.containsAll(java.util.List.of("resetToken", "password", "passwordConfirm")));
                assertFalse(required.contains("accountId"));
            } else {
                assertTrue(required.containsAll(java.util.List.of("loginId", "email")));
            }
            if (endpoint.equals("verify")) {
                assertTrue(required.contains("code"));
            }
            var responses = object(operation.get("responses"));
            assertTrue(responses.containsKey(endpoint.equals("code") ? "202" : "200"));
            assertTrue(responses.keySet().containsAll(java.util.List.of("400", "429", "503")));
        }
    }

    @Test
    void realHttpVerificationReturnsJsonAndNoStore() throws Exception {
        var request = HttpRequest.newBuilder(base.resolve("/api/auth/password-reset/verify"))
                .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(
                        "{\"loginId\":\"guardian1\",\"email\":\"guardian@example.com\",\"code\":\"123456\"}")).build();
        var response = client.send(request, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, response.statusCode());
        assertEquals("no-store", response.headers().firstValue("Cache-Control").orElseThrow());
        assertTrue(response.headers().firstValue("Content-Type").orElseThrow().startsWith("application/json"));
        var body = json.readValue(response.body(), Map.class);
        assertEquals("test-only-token", object(body.get("data")).get("resetToken"));
    }

    @Test
    void realHttpConfirmReturnsMessageWithoutCredentialsOrTokens() throws Exception {
        var request = HttpRequest.newBuilder(base.resolve("/api/auth/password-reset/confirm"))
                .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(
                        "{\"resetToken\":\"test-only-token\",\"password\":\"new-password-123\","
                                + "\"passwordConfirm\":\"new-password-123\"}")).build();
        var response = client.send(request, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, response.statusCode());
        assertEquals("no-store", response.headers().firstValue("Cache-Control").orElseThrow());
        assertFalse(response.body().contains("new-password-123"));
        assertFalse(response.body().contains("test-only-token"));
    }

    private static Map<?, ?> object(Object value) {
        return assertInstanceOf(Map.class, value);
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration(excludeName = "org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration")
    @Import({PasswordResetController.class, GlobalExceptionHandler.class, OpenApiConfig.class})
    static class ContractApplication {
        @Bean
        PasswordResetUseCase reset() {
            var reset = mock(PasswordResetUseCase.class);
            when(reset.verifyCode(any(), any(), anyString())).thenReturn("test-only-token");
            return reset;
        }
    }
}
