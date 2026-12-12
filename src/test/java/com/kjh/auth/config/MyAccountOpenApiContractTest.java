package com.kjh.auth.config;

import static org.junit.jupiter.api.Assertions.*;

import com.kjh.auth.account.adapter.in.web.MyAccountController;
import com.kjh.auth.account.application.exception.MyAccountException;
import com.kjh.auth.account.application.exception.MyAccountException.Error;
import com.kjh.auth.account.application.port.in.MyAccountUseCase;
import com.kjh.auth.account.application.port.in.dto.MyAccountResult;
import com.kjh.auth.common.adapter.in.web.GlobalExceptionHandler;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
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
class MyAccountOpenApiContractTest {
    private static final String PATH = "/api/auth/accounts/me";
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
    @CsvSource({"200,access-token,success", "401,missingHeader,authenticationRequired",
            "401,duplicateHeader,authenticationRequired", "401,basic,authenticationRequired",
            "401,invalid,authenticationRequired", "503,storage,serviceUnavailable",
            "500,unexpected,internalServerError"})
    void documentedExamplesMatchActualHttpResponses(int expected, String scenario, String example) throws Exception {
        var request = HttpRequest.newBuilder(base.resolve(PATH)).GET();
        switch (scenario) {
            case "missingHeader" -> { }
            case "duplicateHeader" -> request.header("Authorization", "Bearer access-token")
                    .header("Authorization", "Bearer forged-token");
            case "basic" -> request.header("Authorization", "Basic access-token");
            default -> request.header("Authorization", "Bearer " + scenario);
        }
        var actual = client.send(request.build(), HttpResponse.BodyHandlers.ofString());
        assertEquals(expected, actual.statusCode());
        assertEquals("no-store", actual.headers().firstValue("Cache-Control").orElseThrow());
        assertEquals("application/json", actual.headers().firstValue("Content-Type").orElseThrow());
        var data = json.readValue(actual.body(), Map.class);
        var response = object(object(operation().get("responses")).get(Integer.toString(expected)));
        var media = object(object(response.get("content")).get("application/json"));
        assertEquals("#/components/schemas/" + (expected == 200 ? "MyAccountSuccess" : "ErrorResponse"),
                object(media.get("schema")).get("$ref"));
        assertEquals(object(object(media.get("examples")).get(example)).get("value"), data);
        assertFalse(actual.body().contains("password"));
    }

    @Test
    void openApiDocumentsBearerResponsesAndNullableSocialFields() {
        assertEquals(Set.of("200", "401", "503", "500"), object(operation().get("responses")).keySet());
        List<?> parameters = assertInstanceOf(List.class, operation().get("parameters"));
        var authorization = parameters.stream().map(MyAccountOpenApiContractTest::object)
                .filter(parameter -> "Authorization".equals(parameter.get("name"))).findFirst().orElseThrow();
        assertEquals(true, authorization.get("required"));
        var schemas = object(object(document.get("components")).get("schemas"));
        var fields = object(object(schemas.get("MyAccountResponse")).get("properties"));
        assertEquals(Set.of("accountId", "loginId", "name", "phoneNumber", "email", "address", "gender", "birthDate"),
                fields.keySet());
        for (String nullable : List.of("loginId", "phoneNumber", "address", "gender", "birthDate")) {
            assertTrue(assertInstanceOf(List.class, object(fields.get(nullable)).get("type")).contains("null"),
                    nullable);
        }
    }

    @Test
    void disabledJwtDoesNotExposeAccountLookup() throws Exception {
        try (var disabled = application(false)) {
            var response = client.send(HttpRequest.newBuilder(address(disabled).resolve(PATH))
                    .header("Authorization", "Bearer access-token").GET().build(),
                    HttpResponse.BodyHandlers.ofString());
            assertEquals(404, response.statusCode());
        }
    }

    private Map<?, ?> operation() {
        return object(object(object(document.get("paths")).get(PATH)).get("get"));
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
        return app.run("--spring.config.location=optional:classpath:my-account-contract-does-not-exist.properties",
                "--server.port=0", "--auth.login.jwt.enabled=" + enabled,
                "--eureka.client.enabled=false", "--spring.cloud.discovery.enabled=false",
                "--spring.main.banner-mode=off", "--logging.level.root=ERROR");
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration(excludeName = "org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration")
    @Import({MyAccountController.class, GlobalExceptionHandler.class, OpenApiConfig.class})
    static class ContractApplication {
        @Bean
        MyAccountUseCase myAccount() {
            return token -> switch (token) {
                case "access-token" -> new MyAccountResult(UUID.fromString("3f2b8c1e-7d4a-4e9b-9a51-2c6f0e8d1b7a"),
                        "caregiver01", "홍길동", "01012345678", "caregiver@example.com", "서울특별시 중구 세종대로 110",
                        "FEMALE", LocalDate.of(1980, 5, 17));
                case "storage" -> throw new MyAccountException(Error.SERVICE_UNAVAILABLE);
                case "unexpected" -> throw new IllegalStateException("Synthetic contract test failure");
                default -> throw new MyAccountException(Error.AUTHENTICATION_REQUIRED);
            };
        }
    }
}
