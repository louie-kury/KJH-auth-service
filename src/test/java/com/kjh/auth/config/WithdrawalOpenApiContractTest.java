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
class WithdrawalOpenApiContractTest {
    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient client = HttpClient.newHttpClient();
    private ConfigurableApplicationContext context;
    private URI base;
    private Map<?, ?> document;

    @BeforeAll
    void start() throws Exception {
        context = application(true);
        base = address(context);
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
    @CsvSource({"200,success,success", "400,missing,fieldValidation", "400,unknownField,fieldValidation",
            "400,invalidJson,invalidJson", "400,type,fieldValidation", "401,missingHeader,authenticationRequired",
            "401,duplicateHeader,authenticationRequired", "401,password,invalidPassword",
            "401,social,reauthenticationRequired",
            "413,large,bodyTooLarge", "415,media,unsupportedMediaType", "503,storage,serviceUnavailable",
            "500,unexpected,internalServerError"})
    void documentedExamplesMatchActualHttpResponses(int expected, String scenario, String example) throws Exception {
        String body = switch (scenario) {
            case "missing" -> "{\"password\":null}";
            case "social" -> "{}";
            case "unknownField" -> "{\"password\":\"correct\",\"accountId\":\"other\"}";
            case "invalidJson" -> "{";
            case "type" -> "{\"password\":123}";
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
        assertEquals("application/json", actual.headers().firstValue("Content-Type").orElseThrow());
        var response = object(object(operation().get("responses")).get(Integer.toString(expected)));
        var header = object(object(object(response.get("headers")).get("Cache-Control")).get("schema"));
        assertEquals("string", header.get("type"));
        assertEquals("no-store", header.get("example"));
        var content = object(response.get("content"));
        assertEquals(Set.of("application/json"), content.keySet());
        var media = object(content.get("application/json"));
        assertEquals("#/components/schemas/" + (expected == 200 ? "WithdrawalSuccess" : "ErrorResponse"),
                object(media.get("schema")).get("$ref"));
        Object documented = object(object(media.get("examples")).get(example)).get("value");
        assertEquals(documented, data);
        if (expected == 200) {
            assertTrue(data.containsKey("data"));
            assertNull(data.get("data"));
        }
    }

    @Test
    void openApiDocumentsOptionalPasswordBearerAndFailureStatuses() throws Exception {
        assertEquals(Set.of("200", "400", "401", "413", "415", "503", "500"),
                object(operation().get("responses")).keySet());
        List<?> parameters = assertInstanceOf(List.class, operation().get("parameters"));
        var authorization = parameters.stream()
                .map(WithdrawalOpenApiContractTest::object)
                .filter(parameter -> "Authorization".equals(parameter.get("name"))).findFirst().orElseThrow();
        assertEquals("header", authorization.get("in"));
        assertEquals(true, authorization.get("required"));
        var schemas = object(object(document.get("components")).get("schemas"));
        var schema = object(schemas.get("WithdrawalRequest"));
        assertNull(schema.get("required"));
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

    private Map<?, ?> operation() {
        return object(object(object(document.get("paths")).get("/api/auth/withdrawal")).get("post"));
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
                if (password == null) {
                    throw new WithdrawalException(Error.REAUTHENTICATION_REQUIRED);
                }
                switch (password) {
                    case "password" -> throw new WithdrawalException(Error.INVALID_PASSWORD);
                    case "storage" -> throw new WithdrawalException(Error.SERVICE_UNAVAILABLE);
                    case "unexpected" -> throw new IllegalStateException("Synthetic contract test failure");
                    default -> { }
                }
            };
        }
    }
}
