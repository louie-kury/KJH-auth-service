package com.kjh.auth.config;

import static org.junit.jupiter.api.Assertions.*;

import com.kjh.auth.common.adapter.in.web.GlobalExceptionHandler;
import com.kjh.auth.recovery.adapter.in.web.LoginIdRecoveryController;
import com.kjh.auth.recovery.application.exception.LoginIdRecoveryException;
import com.kjh.auth.recovery.application.exception.LoginIdRecoveryException.Error;
import com.kjh.auth.recovery.application.port.in.LoginIdRecoveryUseCase;
import com.kjh.auth.account.domain.Email;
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
class LoginIdRecoveryOpenApiContractTest {
    private static final String PATH = "/api/auth/find-login-id";
    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient client = HttpClient.newHttpClient();
    private ConfigurableApplicationContext context;
    private URI base;
    private Map<?, ?> document;

    @BeforeAll
    void start() throws Exception {
        var app = new SpringApplication(ContractApplication.class);
        app.setLogStartupInfo(false);
        context = app.run("--spring.config.location=optional:classpath:recovery-contract-does-not-exist.properties",
                "--server.port=0", "--eureka.client.enabled=false", "--spring.cloud.discovery.enabled=false",
                "--spring.main.banner-mode=off", "--logging.level.root=ERROR");
        base = URI.create("http://127.0.0.1:" + ((WebServerApplicationContext) context).getWebServer().getPort());
        var response = client.send(HttpRequest.newBuilder(base.resolve("/v3/api-docs")).GET().build(),
                HttpResponse.BodyHandlers.ofString());
        assertEquals(200, response.statusCode());
        document = json.readValue(response.body(), Map.class);
    }

    @AfterAll
    void stop() {
        if (context != null) {
            context.close();
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {202, 429, 503})
    void documentedJsonExamplesAndHeadersMatchActualResponses(int status) throws Exception {
        String email = status == 429 ? "limited@example.com" : status == 503 ? "unavailable@example.com" : "guardian@example.com";
        var request = HttpRequest.newBuilder(base.resolve(PATH)).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{\"email\":\"" + email + "\"}")).build();
        var actual = client.send(request, HttpResponse.BodyHandlers.ofString());
        assertEquals(status, actual.statusCode());
        assertTrue(actual.headers().firstValue("Content-Type").orElseThrow().startsWith("application/json"));
        assertEquals("no-store", actual.headers().firstValue("Cache-Control").orElseThrow());
        Map<?, ?> response = response(status);
        Map<?, ?> headers = object(response.get("headers"));
        assertEquals("no-store", object(object(headers.get("Cache-Control")).get("schema")).get("example"));
        Map<?, ?> content = object(response.get("content"));
        assertEquals(Set.of("application/json"), content.keySet());
        var media = object(content.get("application/json"));
        Object example = object(object(media.get("examples")).get("response")).get("value");
        assertEquals(example, json.readValue(actual.body(), Map.class));
        if (status == 429) {
            assertEquals("60", actual.headers().firstValue("Retry-After").orElseThrow());
            assertEquals(60, object(object(headers.get("Retry-After")).get("schema")).get("example"));
        }
    }

    @Test
    void acceptedSchemaRequiresInteger202AndStringMessage() {
        var schemas = object(object(document.get("components")).get("schemas"));
        var media = object(object(response(202).get("content")).get("application/json"));
        assertEquals("#/components/schemas/LoginIdRecoveryAccepted", object(media.get("schema")).get("$ref"));
        var accepted = object(schemas.get("LoginIdRecoveryAccepted"));
        assertEquals(List.of("code", "data"), accepted.get("required"));
        var properties = object(accepted.get("properties"));
        assertEquals("integer", object(properties.get("code")).get("type"));
        assertEquals(202, object(properties.get("code")).get("const"));
        assertEquals("#/components/schemas/LoginIdRecoveryAcceptedData", object(properties.get("data")).get("$ref"));
        var data = object(schemas.get("LoginIdRecoveryAcceptedData"));
        assertEquals(List.of("message"), data.get("required"));
        assertEquals("string", object(object(data.get("properties")).get("message")).get("type"));
    }

    private Map<?, ?> response(int status) {
        var operation = object(object(object(document.get("paths")).get(PATH)).get("post"));
        return object(object(operation.get("responses")).get(Integer.toString(status)));
    }

    private static Map<?, ?> object(Object value) {
        return assertInstanceOf(Map.class, value);
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration(excludeName = "org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration")
    @Import({LoginIdRecoveryController.class, GlobalExceptionHandler.class, OpenApiConfig.class})
    static class ContractApplication {
        @Bean
        LoginIdRecoveryUseCase recovery() {
            return new LoginIdRecoveryUseCase() {
                @Override
                public void countRequest() {}

                @Override
                public void recover(Email email) {
                    if (email.value().startsWith("limited@")) {
                        throw new LoginIdRecoveryException(Error.RATE_LIMITED, 60);
                    }
                    if (email.value().startsWith("unavailable@")) {
                        throw new LoginIdRecoveryException(Error.SERVICE_UNAVAILABLE, 0);
                    }
                }
            };
        }
    }
}
