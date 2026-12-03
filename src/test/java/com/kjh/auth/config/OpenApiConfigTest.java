package com.kjh.auth.config;

import com.kjh.auth.signup.adapter.in.web.CaregiverSignupController;
import com.kjh.auth.login.adapter.in.web.JwksController;
import com.kjh.auth.login.adapter.in.web.LoginController;
import com.kjh.auth.signup.adapter.in.web.LoginIdAvailabilityController;
import com.kjh.auth.signup.adapter.in.web.NicknameAvailabilityController;
import com.kjh.auth.signup.adapter.in.web.SignupEmailVerificationController;
import com.kjh.auth.signup.application.port.in.CaregiverSignupUseCase;
import com.kjh.auth.login.application.port.in.JwtPublicKeys;
import com.kjh.auth.signup.application.port.in.LoginIdAvailabilityUseCase;
import com.kjh.auth.login.application.port.in.LoginUseCase;
import com.kjh.auth.signup.application.port.in.NicknameAvailabilityUseCase;
import com.kjh.auth.signup.application.port.in.SignupEmailVerificationUseCase;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Base64;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class OpenApiConfigTest {
    private final WebApplicationContextRunner contextRunner = new WebApplicationContextRunner()
            .withInitializer(new ConfigDataApplicationContextInitializer())
            .withUserConfiguration(TestApplication.class)
            .withBean(CaregiverSignupUseCase.class, () -> mock(CaregiverSignupUseCase.class))
            .withBean(SignupEmailVerificationUseCase.class, () -> mock(SignupEmailVerificationUseCase.class))
            .withBean(LoginIdAvailabilityUseCase.class, () -> mock(LoginIdAvailabilityUseCase.class))
            .withBean(NicknameAvailabilityUseCase.class, () -> mock(NicknameAvailabilityUseCase.class))
            .withBean(LoginUseCase.class, () -> mock(LoginUseCase.class))
            .withBean(JwtPublicKeys.class, () -> mock(JwtPublicKeys.class))
            .withBean(Clock.class, Clock::systemUTC)
            .withPropertyValues("spring.config.import=", "eureka.client.enabled=false", "auth.login.jwt.enabled=false",
                    "auth.login.trusted-peers=127.0.0.1");

    @Test
    void disablesDocumentationByDefault() {
        contextRunner.run(context -> {
            assertThat(context).hasNotFailed();
            var mvc = MockMvcBuilders.webAppContextSetup(context).build();

            mvc.perform(get("/api/docs")).andExpect(status().isNotFound());
            mvc.perform(get("/swagger-ui/index.html")).andExpect(status().isNotFound());
        });
    }

    @Test
    void enablesDocumentationWithLocalProfile() {
        contextRunner.withPropertyValues("spring.profiles.active=local").run(context -> {
            assertThat(context).hasNotFailed();
            var mvc = MockMvcBuilders.webAppContextSetup(context).build();

            mvc.perform(get("/api/docs")).andExpect(status().isOk())
                    .andExpect(jsonPath("$.paths['/.well-known/jwks.json'].get").exists());
            mvc.perform(get("/v3/api-docs")).andExpect(status().isNotFound());
            mvc.perform(get("/swagger-ui/index.html")).andExpect(status().isOk());
        });
    }

    @Test
    void enablesDocumentationWithoutSwaggerUiWithDockerProfile() {
        contextRunner.withPropertyValues("spring.profiles.active=docker").run(context -> {
            assertThat(context).hasNotFailed();
            var mvc = MockMvcBuilders.webAppContextSetup(context).build();

            mvc.perform(get("/api/docs")).andExpect(status().isOk())
                    .andExpect(jsonPath("$.info.title").value("KJH Auth API"))
                    .andExpect(jsonPath("$.paths['/api/auth/login'].post").exists())
                    .andExpect(jsonPath("$.paths['/.well-known/jwks.json']").doesNotExist());
            mvc.perform(get("/v3/api-docs")).andExpect(status().isNotFound());
            mvc.perform(get("/swagger-ui/index.html")).andExpect(status().isNotFound());
        });
    }

    @Test
    void hidesJwksDocumentationButPreservesEndpointWithDockerProfile() {
        contextRunner.withPropertyValues("spring.profiles.active=docker", "auth.login.jwt.enabled=true")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    when(context.getBean(JwtPublicKeys.class).publicJwks()).thenReturn(Map.of("keys", List.of()));
                    var mvc = MockMvcBuilders.webAppContextSetup(context).build();

                    mvc.perform(get("/api/docs")).andExpect(status().isOk())
                            .andExpect(jsonPath("$.paths['/api/auth/login'].post").exists())
                            .andExpect(jsonPath("$.paths['/.well-known/jwks.json']").doesNotExist());
                    mvc.perform(get("/.well-known/jwks.json")).andExpect(status().isOk())
                            .andExpect(jsonPath("$.keys").isArray());
                });
    }

    @Test
    void servesSwaggerAndDocumentsEnabledSignupEndpoints() {
        contextRunner.withPropertyValues("springdoc.api-docs.enabled=true", "springdoc.swagger-ui.enabled=true")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    var mvc = MockMvcBuilders.webAppContextSetup(context).build();

                    mvc.perform(get("/swagger-ui/index.html")).andExpect(status().isOk())
                            .andExpect(content().contentTypeCompatibleWith("text/html"));
                    mvc.perform(get("/api/docs")).andExpect(status().isOk())
                            .andExpect(jsonPath("$.info.title").value("KJH Auth API"))
                            .andExpect(jsonPath("$.paths['/api/auth/signup/caregiver'].post.requestBody.content['application/json'].schema['$ref']")
                                    .value("#/components/schemas/CaregiverSignupRequest"))
                            .andExpect(jsonPath("$.paths['/api/auth/signup/caregiver'].post.responses['201']").exists())
                            .andExpect(jsonPath("$.paths['/api/auth/signup/login-id/check'].post").exists())
                            .andExpect(jsonPath("$.paths['/api/auth/signup/nickname/check'].post").exists())
                            .andExpect(jsonPath("$.paths['/api/auth/signup/email/code'].post.responses['202']").exists())
                            .andExpect(jsonPath("$.paths['/api/auth/signup/email/verify'].post").exists())
                            .andExpect(jsonPath("$.paths['/api/auth/signup/email/proof/revoke'].post").exists())
                            .andExpect(jsonPath("$.paths['/api/auth/login'].post.requestBody.content['application/json'].schema['$ref']")
                                    .value("#/components/schemas/LoginRequest"))
                            .andExpect(jsonPath("$.paths['/api/auth/login'].post.responses['200'].content['application/json'].schema['$ref']")
                                    .value("#/components/schemas/LoginSuccess"))
                            .andExpect(jsonPath("$.paths['/api/auth/login'].post.responses['401'].content['application/json'].example.errorCode")
                                    .value("INVALID_CREDENTIALS"))
                            .andExpect(jsonPath("$.paths['/api/auth/login'].post.parameters[?(@.name == 'X-Client-IP')].required")
                                    .value(org.hamcrest.Matchers.contains(true)))
                            .andExpect(jsonPath("$.paths['/.well-known/jwks.json'].get.responses['200'].content['application/json'].schema['$ref']")
                                    .value("#/components/schemas/JwksResponse"))
                            .andExpect(jsonPath("$.components.schemas.JwksResponse.properties.keys.items['$ref']")
                                    .value("#/components/schemas/RsaPublicJwk"))
                            .andExpect(jsonPath("$.components.schemas.CaregiverSignupRequest.required")
                                    .isArray())
                            .andExpect(jsonPath("$.components.schemas.CaregiverSignupSuccess.properties.data['$ref']")
                                    .value("#/components/schemas/CaregiverSignupResponse"));
                    mvc.perform(post("/api/auth/login")).andExpect(status().isNotFound());
                    mvc.perform(get("/.well-known/jwks.json")).andExpect(status().isNotFound());
                });
    }

    @Test
    void preservesSignupRequestsAndResponses() {
        contextRunner.withPropertyValues("springdoc.api-docs.enabled=true")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    var documentation = MockMvcBuilders.webAppContextSetup(context).build()
                            .perform(get("/api/docs")).andExpect(status().isOk());
                    var endpoints = Map.of(
                            "caregiver", List.of("CaregiverSignupRequest", "201", "CaregiverSignupSuccess"),
                            "login-id/check", List.of("LoginIdCheckRequest", "200", "AvailabilitySuccess"),
                            "nickname/check", List.of("NicknameCheckRequest", "200", "AvailabilitySuccess"),
                            "email/code", List.of("EmailCodeRequest", "202", "EmptySuccess"),
                            "email/verify", List.of("EmailVerifyRequest", "200", "EmailVerifySuccess"),
                            "email/proof/revoke", List.of("EmailProofRevokeRequest", "200", "EmptySuccess"));
                    for (var endpoint : endpoints.entrySet()) {
                        String operation = "$.paths['/api/auth/signup/" + endpoint.getKey() + "'].post";
                        var expected = endpoint.getValue();
                        String success = operation + ".responses['" + expected.get(1) + "'].content['application/json']";
                        documentation.andExpect(jsonPath(operation + ".requestBody.required").value(true))
                                .andExpect(jsonPath(operation + ".description").isNotEmpty())
                                .andExpect(jsonPath(operation + ".requestBody.content['application/json'].schema['$ref']")
                                        .value("#/components/schemas/" + expected.get(0)))
                                .andExpect(jsonPath(success + ".schema['$ref']")
                                        .value("#/components/schemas/" + expected.get(2)))
                                .andExpect(jsonPath(success + ".example.code").value(Integer.parseInt(expected.get(1))))
                                .andExpect(jsonPath(operation + ".responses['400'].description")
                                        .value(org.hamcrest.Matchers.containsString("VALIDATION_FAILED")))
                                .andExpect(jsonPath(operation + ".responses['503'].description")
                                        .value(org.hamcrest.Matchers.containsString("SERVICE_UNAVAILABLE")));
                    }
                    for (String action : List.of("code", "verify")) {
                        String operation = "$.paths['/api/auth/signup/email/" + action + "'].post";
                        documentation.andExpect(jsonPath(operation + ".parameters[?(@.name == 'X-Client-IP')]").exists())
                                .andExpect(jsonPath(operation + ".responses['429'].headers['Retry-After']").exists())
                                .andExpect(jsonPath(operation + ".responses['409'].content['application/json'].example.errorCode")
                                        .value("EMAIL_ALREADY_EXISTS"));
                    }
                    for (String action : List.of("verify", "proof/revoke")) {
                        documentation.andExpect(jsonPath("$.paths['/api/auth/signup/email/" + action
                                        + "'].post.responses['200'].headers['Cache-Control'].schema.example")
                                .value("no-store"));
                    }
                    documentation.andExpect(jsonPath("$.paths['/api/auth/signup/email/code'].post.responses['429'].description")
                                    .value(org.hamcrest.Matchers.allOf(
                                            org.hamcrest.Matchers.containsString("EMAIL_RESEND_COOLDOWN"),
                                            org.hamcrest.Matchers.containsString("EMAIL_SEND_LIMIT_EXCEEDED"),
                                            org.hamcrest.Matchers.containsString("RATE_LIMITED"))))
                            .andExpect(jsonPath("$.paths['/api/auth/signup/email/verify'].post.responses['400'].description")
                                    .value(org.hamcrest.Matchers.allOf(
                                            org.hamcrest.Matchers.containsString("VERIFICATION_CODE_MISMATCH"),
                                            org.hamcrest.Matchers.containsString("VERIFICATION_CODE_UNAVAILABLE"))))
                            .andExpect(jsonPath("$.components.schemas.EmailCodeRequest.properties.email.example").value("user@example.com"))
                            .andExpect(jsonPath("$.components.schemas.EmailVerifyRequest.properties.code.example").value("012345"));
                });
    }

    @Test
    void documentsCanonicalProofTokensAndLoginRetryTime() {
        contextRunner.withPropertyValues("springdoc.api-docs.enabled=true").run(context -> {
            assertThat(context).hasNotFailed();
            var result = MockMvcBuilders.webAppContextSetup(context).build()
                    .perform(get("/api/docs")).andExpect(status().isOk())
                    .andExpect(jsonPath("$.paths['/api/auth/login'].post.responses['429'].headers['Retry-After'].schema.example")
                            .value(10))
                    .andReturn().getResponse().getContentAsString();

            String alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_";
            for (String schema : List.of("CaregiverSignupRequest", "EmailProofRevokeRequest")) {
                String expression = com.jayway.jsonpath.JsonPath.read(result,
                        "$.components.schemas." + schema + ".properties.emailVerificationProof.pattern");
                Pattern pattern = Pattern.compile(expression);
                for (char last : alphabet.toCharArray()) {
                    String token = "A".repeat(42) + last;
                    boolean canonical = Base64.getUrlEncoder().withoutPadding()
                            .encodeToString(Base64.getUrlDecoder().decode(token)).equals(token);
                    assertThat(pattern.matcher(token).matches()).as("%s: %s", schema, token).isEqualTo(canonical);
                }
            }
        });
    }

    @Test
    void documentsLoginAndPublicKeysWhenTheLoginFeatureIsEnabled() {
        contextRunner.withPropertyValues("springdoc.api-docs.enabled=true", "springdoc.swagger-ui.enabled=true",
                        "auth.login.jwt.enabled=true")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    var mvc = MockMvcBuilders.webAppContextSetup(context).build();

                    mvc.perform(get("/api/docs")).andExpect(status().isOk())
                            .andExpect(jsonPath("$.components.schemas.LoginRequest.properties.loginId.example").value("caregiver01"))
                            .andExpect(jsonPath("$.components.schemas.LoginResponse.required")
                                    .value(org.hamcrest.Matchers.containsInAnyOrder("accessToken", "refreshToken")))
                            .andExpect(jsonPath("$.components.schemas.LoginResponse.properties.accessToken.example")
                                    .value("example-access-token"))
                            .andExpect(jsonPath("$.components.schemas.LoginResponse.properties.refreshToken.example")
                                    .value("example-refresh-token"))
                            .andExpect(jsonPath("$.components.schemas.ErrorResponse.required")
                                    .value(org.hamcrest.Matchers.containsInAnyOrder("code", "errorCode", "message")))
                            .andExpect(jsonPath("$.components.schemas.ErrorResponse.properties.details.description")
                                    .value(org.hamcrest.Matchers.containsString("생략")))
                            .andExpect(jsonPath("$.components.schemas.FieldError.required")
                                    .value(org.hamcrest.Matchers.containsInAnyOrder("field", "message")))
                            .andExpect(jsonPath("$.paths['/api/auth/login'].post.requestBody.content['application/json'].schema['$ref']")
                                    .value("#/components/schemas/LoginRequest"))
                            .andExpect(jsonPath("$.paths['/api/auth/login'].post.responses['200'].content['application/json'].schema['$ref']")
                                    .value("#/components/schemas/LoginSuccess"))
                            .andExpect(jsonPath("$.paths['/api/auth/login'].post.parameters[?(@.name == 'X-Client-IP')].required")
                                    .value(org.hamcrest.Matchers.contains(true)))
                            .andExpect(jsonPath("$.paths['/api/auth/login'].post.requestBody.required").value(true))
                            .andExpect(jsonPath("$.paths['/api/auth/login'].post.responses['200'].content['application/json'].example.data.accessToken")
                                    .value("example-access-token"))
                            .andExpect(jsonPath("$.paths['/api/auth/login'].post.responses['200'].content['application/json'].example.data.refreshToken")
                                    .value("example-refresh-token"))
                            .andExpect(jsonPath("$.paths['/api/auth/login'].post.responses['400'].content['application/json'].example.errorCode")
                                    .value("VALIDATION_FAILED"))
                            .andExpect(jsonPath("$.paths['/api/auth/login'].post.responses['401'].content['application/json'].example.errorCode")
                                    .value("INVALID_CREDENTIALS"))
                            .andExpect(jsonPath("$.paths['/api/auth/login'].post.responses['429'].content['application/json'].example.errorCode")
                                    .value("RATE_LIMITED"))
                            .andExpect(jsonPath("$.paths['/api/auth/login'].post.responses['503'].content['application/json'].example.errorCode")
                                    .value("SERVICE_UNAVAILABLE"))
                            .andExpect(jsonPath("$.paths['/api/auth/login'].post.responses['200'].headers['Cache-Control'].schema.example")
                                    .value("no-store"))
                            .andExpect(jsonPath("$.paths['/api/auth/login'].post.responses['429'].headers['Retry-After']")
                                    .exists())
                            .andExpect(jsonPath("$.paths['/.well-known/jwks.json'].get.responses['200'].content['application/json'].schema['$ref']")
                                    .value("#/components/schemas/JwksResponse"))
                            .andExpect(jsonPath("$.components.schemas.JwksResponse.properties.keys.items['$ref']")
                                    .value("#/components/schemas/RsaPublicJwk"))
                            .andExpect(jsonPath("$.components.schemas.RsaPublicJwk.required")
                                    .value(org.hamcrest.Matchers.containsInAnyOrder("kty", "kid", "n", "e")))
                            .andExpect(jsonPath("$.components.schemas.RsaPublicJwk.properties.kty").exists())
                            .andExpect(jsonPath("$.components.schemas.RsaPublicJwk.properties.kid").exists())
                            .andExpect(jsonPath("$.components.schemas.RsaPublicJwk.properties.n").exists())
                            .andExpect(jsonPath("$.components.schemas.RsaPublicJwk.properties.e").exists())
                            .andExpect(jsonPath("$.components.schemas.RsaPublicJwk.properties.d").doesNotExist());
                });
    }

    @Test
    void preservesSharedErrorResponsesAndTheirReferences() {
        contextRunner.withPropertyValues("springdoc.api-docs.enabled=true", "springdoc.swagger-ui.enabled=true",
                        "auth.login.jwt.enabled=true")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    var mvc = MockMvcBuilders.webAppContextSetup(context).build();
                    var documentation = mvc.perform(get("/api/docs")).andExpect(status().isOk());

                    for (String path : List.of("/api/auth/login", "/api/auth/signup/caregiver",
                            "/api/auth/signup/login-id/check", "/api/auth/signup/nickname/check",
                            "/api/auth/signup/email/code", "/api/auth/signup/email/verify",
                            "/api/auth/signup/email/proof/revoke")) {
                        for (var example : Map.of("400", "입력한 정보를 다시 확인해 주세요.",
                                "503", "일시적으로 요청을 처리할 수 없습니다. 잠시 후 다시 시도해 주세요.").entrySet()) {
                            documentation.andExpect(jsonPath("$.paths['" + path + "'].post.responses['"
                                            + example.getKey() + "'].content['application/json'].example.message")
                                    .value(example.getValue()));
                        }
                        for (var response : Map.of("413", "RequestBodyTooLarge", "415", "UnsupportedMediaType",
                                "500", "InternalServerError").entrySet()) {
                            documentation.andExpect(jsonPath("$.paths['" + path + "'].post.responses['"
                                            + response.getKey() + "']['$ref']")
                                    .value("#/components/responses/" + response.getValue()));
                        }
                    }
                    for (String path : List.of("/api/auth/login", "/api/auth/signup/email/code",
                            "/api/auth/signup/email/verify", "/api/auth/signup/email/proof/revoke")) {
                        documentation.andExpect(jsonPath("$.paths['" + path + "'].post.responses['403']['$ref']")
                                .value("#/components/responses/RequestSourceUntrusted"));
                    }
                    documentation.andExpect(jsonPath("$.paths['/.well-known/jwks.json'].get.responses['500']['$ref']")
                            .value("#/components/responses/InternalServerError"));

                    var examples = Map.of(
                            "RequestSourceUntrusted", Map.of("code", 403, "errorCode", "REQUEST_SOURCE_UNTRUSTED",
                                    "message", "요청을 확인할 수 없습니다. 잠시 후 다시 시도해 주세요."),
                            "RequestBodyTooLarge", Map.of("code", 413, "errorCode", "REQUEST_BODY_TOO_LARGE",
                                    "message", "요청 내용이 너무 깁니다. 내용을 줄여 다시 시도해 주세요."),
                            "UnsupportedMediaType", Map.of("code", 415, "errorCode", "UNSUPPORTED_MEDIA_TYPE",
                                    "message", "요청 형식이 올바르지 않습니다. 다시 시도해 주세요."),
                            "InternalServerError", Map.of("code", 500, "errorCode", "INTERNAL_SERVER_ERROR",
                                    "message", "일시적으로 요청을 처리할 수 없습니다. 잠시 후 다시 시도해 주세요."));
                    for (var example : examples.entrySet()) {
                        String component = "$.components.responses." + example.getKey();
                        documentation.andExpect(jsonPath(component + ".description")
                                        .value(org.hamcrest.Matchers.containsString((String) example.getValue().get("errorCode"))))
                                .andExpect(jsonPath(component + ".content['application/json'].schema['$ref']")
                                        .value("#/components/schemas/ErrorResponse"))
                                .andExpect(jsonPath(component + ".content['application/json'].example.code")
                                        .value(example.getValue().get("code")))
                                .andExpect(jsonPath(component + ".content['application/json'].example.errorCode")
                                        .value(example.getValue().get("errorCode")))
                                .andExpect(jsonPath(component + ".content['application/json'].example.message")
                                        .value(example.getValue().get("message")));
                    }
                });
    }

    @Configuration(proxyBeanMethods = false)
    @EnableAutoConfiguration(exclude = DataSourceAutoConfiguration.class)
    @Import({OpenApiConfig.class, CaregiverSignupController.class, LoginController.class,
            LoginIdAvailabilityController.class, NicknameAvailabilityController.class,
            SignupEmailVerificationController.class, JwksController.class})
    static class TestApplication {
    }
}
