package com.kjh.auth.config;

import static org.junit.jupiter.api.Assertions.*;

import com.kjh.auth.common.adapter.in.web.GlobalExceptionHandler;
import com.kjh.auth.withdrawal.adapter.in.web.WithdrawalController;
import com.kjh.auth.withdrawal.application.exception.WithdrawalException;
import com.kjh.auth.withdrawal.application.exception.WithdrawalException.Error;
import com.kjh.auth.withdrawal.application.port.in.WithdrawAccountUseCase;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;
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
class WithdrawalOpenApiContractTest {
    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient client = HttpClient.newHttpClient();
    private ConfigurableApplicationContext context;
    private URI base;

    @BeforeAll
    void start() {
        context = application(true);
        base = address(context);
    }

    @AfterAll
    void stop() {
        if (context != null) {
            context.close();
        }
    }

    @ParameterizedTest
    @CsvSource({"200,success", "400,missing", "400,unknownField", "400,invalidJson", "401,missingHeader",
            "401,duplicateHeader", "401,password", "409,social", "413,large", "415,media", "503,storage"})
    void actualHttpResponsesFollowContract(int expected, String scenario) throws Exception {
        String body = switch (scenario) {
            case "missing" -> "{}";
            case "unknownField" -> "{\"password\":\"correct\",\"accountId\":\"other\"}";
            case "invalidJson" -> "{";
            case "large" -> " ".repeat(16385);
            default -> "{\"password\":\"" + scenario + "\"}";
        };
        var request = HttpRequest.newBuilder(base.resolve("/api/auth/withdrawal"))
                .header("Content-Type", scenario.equals("media") ? "text/plain" : "application/json");
        if (!scenario.equals("missingHeader")) {
            request.header("Authorization", "Bearer access-token");
        }
        if (scenario.equals("duplicateHeader")) {
            request.header("Authorization", "Bearer forged-token");
        }
        var actual = client.send(request.POST(HttpRequest.BodyPublishers.ofString(body)).build(),
                HttpResponse.BodyHandlers.ofString());
        assertEquals(expected, actual.statusCode());
        assertEquals("no-store", actual.headers().firstValue("Cache-Control").orElseThrow());
        var data = json.readValue(actual.body(), Map.class);
        assertEquals(expected, data.get("code"));
        if (expected == 200) {
            assertTrue(data.containsKey("data"));
            assertNull(data.get("data"));
        }
    }

    @Test
    void openApiRequiresOnlyPasswordAndDocumentsBearerAndFailureStatuses() throws Exception {
        var response = client.send(HttpRequest.newBuilder(base.resolve("/v3/api-docs")).GET().build(),
                HttpResponse.BodyHandlers.ofString());
        assertEquals(200, response.statusCode());
        var spec = json.readValue(response.body(), Map.class);
        var operation = object(object(object(spec.get("paths")).get("/api/auth/withdrawal")).get("post"));
        assertTrue(object(operation.get("responses")).keySet().containsAll(
                List.of("200", "400", "401", "409", "413", "415", "503")));
        var schemas = object(object(spec.get("components")).get("schemas"));
        var schema = object(schemas.get("WithdrawalRequest"));
        assertEquals(List.of("password"), schema.get("required"));
        var password = object(object(schema.get("properties")).get("password"));
        assertEquals(true, password.get("writeOnly"));
        var success = object(schemas.get("WithdrawalSuccess"));
        var fields = object(success.get("properties"));
        assertEquals("null", object(fields.get("data")).get("type"));
        assertEquals(200, object(fields.get("code")).get("const"));
    }

    @Test
    void disabledJwtDoesNotExposeWithdrawal() throws Exception {
        try (var disabled = application(false)) {
            var response = client.send(HttpRequest.newBuilder(address(disabled).resolve("/api/auth/withdrawal"))
                    .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString("{}"))
                    .build(), HttpResponse.BodyHandlers.ofString());
            assertEquals(404, response.statusCode());
        }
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
        return app.run("--spring.config.location=optional:classpath:withdrawal-contract-does-not-exist.properties",
                "--server.port=0", "--auth.login.jwt.enabled=" + enabled,
                "--eureka.client.enabled=false", "--spring.cloud.discovery.enabled=false",
                "--spring.main.banner-mode=off", "--logging.level.root=ERROR");
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration(excludeName = "org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration")
    @Import({WithdrawalController.class, GlobalExceptionHandler.class, OpenApiConfig.class})
    static class ContractApplication {
        @Bean
        WithdrawAccountUseCase withdrawal() {
            return (token, password) -> {
                assertEquals("access-token", token);
                switch (password) {
                    case "password" -> throw new WithdrawalException(Error.INVALID_PASSWORD);
                    case "social" -> throw new WithdrawalException(Error.WITHDRAWAL_NOT_ALLOWED);
                    case "storage" -> throw new WithdrawalException(Error.SERVICE_UNAVAILABLE);
                    default -> { }
                }
            };
        }
    }
}
