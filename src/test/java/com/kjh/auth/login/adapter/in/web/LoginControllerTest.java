package com.kjh.auth.login.adapter.in.web;

import com.kjh.auth.common.adapter.in.web.GlobalExceptionHandler;

import com.kjh.auth.common.adapter.in.web.dto.LoginResponse;
import com.kjh.auth.common.adapter.out.crypto.Argon2PasswordHashAdapter;
import com.kjh.auth.login.application.port.in.LoginUseCase;
import com.kjh.auth.login.application.port.in.dto.LoginResult;
import com.kjh.auth.login.application.port.out.AccessTokenIssuer;
import com.kjh.auth.login.application.port.out.CompletePendingProfilePort;
import com.kjh.auth.login.application.port.out.LoginCredentialLookup;
import com.kjh.auth.login.application.service.LoginCredentialVerifier;
import com.kjh.auth.login.application.service.LoginCredentialVerifier.VerifiedCredentials;
import com.kjh.auth.login.application.service.LoginFinalization;
import com.kjh.auth.login.application.service.LoginService;
import com.kjh.auth.login.application.service.RefreshTokenGenerator.IssuedToken;
import com.kjh.auth.account.domain.LoginId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class LoginControllerTest {
    private static final String PATH = "/api/auth/login";
    private static final String PASSWORD = "  Test password  ";
    private static final LoginId LOGIN_ID = new LoginId("TestUser");
    private static final UUID ACCOUNT_UUID = UUID.fromString("12c23385-4df6-4beb-bef5-3985e245f4e4");
    private static final VerifiedCredentials VERIFIED = new VerifiedCredentials(12, ACCOUNT_UUID, "test-hash", null);
    private static final String VALID_BODY = """
            {"loginId":"TestUser","password":"  Test password  "}
            """;

    private final LoginCredentialVerifier credentials = mock(LoginCredentialVerifier.class);
    private final AccessTokenIssuer signer = mock(AccessTokenIssuer.class);
    private final LoginFinalization finalization = mock(LoginFinalization.class);
    private final LoginUseCase login = new LoginService(credentials, signer, finalization);
    private final ObjectMapper json = JsonMapper.builder().build();
    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new LoginController(login, json))
            .setControllerAdvice(new GlobalExceptionHandler()).build();

    @Test
    void rejectsInvalidInputBeforeCredentialLookup() throws Exception {
        mvc.perform(request(MediaType.APPLICATION_JSON, "{"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errorCode").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.message").value("입력한 정보를 다시 확인해 주세요."));
        mvc.perform(request(MediaType.APPLICATION_JSON, """
                        {"loginId":"bad","password":12}
                        """))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errorCode").value("VALIDATION_FAILED"));
        mvc.perform(request(MediaType.APPLICATION_JSON, " ".repeat(16 * 1024 + 1)))
                .andExpect(status().isPayloadTooLarge())
                .andExpect(jsonPath("$.errorCode").value("REQUEST_BODY_TOO_LARGE"))
                .andExpect(jsonPath("$.message").value("요청 내용이 너무 깁니다. 내용을 줄여 다시 시도해 주세요."));
        mvc.perform(request(MediaType.TEXT_PLAIN, VALID_BODY))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.errorCode").value("UNSUPPORTED_MEDIA_TYPE"))
                .andExpect(jsonPath("$.message").value("요청 형식이 올바르지 않습니다. 다시 시도해 주세요."));

        verifyNoInteractions(credentials, signer, finalization);
    }

    @ParameterizedTest
    @ValueSource(strings = {"\\uD800", "\\uDC00", "\\uD800\\uD800", "\\uD800x"})
    void rejectsMalformedUtf16BeforeCredentialLookup(String escapedPassword) throws Exception {
        var lookup = mock(LoginCredentialLookup.class);
        var loginMvc = withCredentialLookup(lookup, new Argon2PasswordHashAdapter());

        loginMvc.perform(request(MediaType.APPLICATION_JSON, loginBody(escapedPassword)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.details[0].field").value("password"));

        verifyNoInteractions(lookup, signer, finalization);
    }

    @Test
    void acceptsSupplementaryCharactersWithNfcAndStillVerifiesCaseAndSpaces() throws Exception {
        var lookup = mock(LoginCredentialLookup.class);
        var passwords = new Argon2PasswordHashAdapter();
        String storedHash = passwords.hash("  A caf\u00e9 \uD83D\uDC36  ");
        when(lookup.findByLoginId(LOGIN_ID)).thenReturn(Optional.of(
                new LoginCredentialLookup.Credential(12, ACCOUNT_UUID, storedHash, true)));
        when(signer.issue(ACCOUNT_UUID)).thenReturn("test-access-token");
        when(finalization.complete(new VerifiedCredentials(12, ACCOUNT_UUID, storedHash, null)))
                .thenReturn(new IssuedToken("test-refresh-token", "test-hash", Instant.EPOCH));
        var loginMvc = withCredentialLookup(lookup, passwords);

        loginMvc.perform(request(MediaType.APPLICATION_JSON, loginBody("  A cafe\\u0301 \\uD83D\\uDC36  ")))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.length()").value(2))
                .andExpect(jsonPath("$.data.accessToken").value("test-access-token"))
                .andExpect(jsonPath("$.data.refreshToken").value("test-refresh-token"));
        loginMvc.perform(request(MediaType.APPLICATION_JSON, loginBody("  a cafe\\u0301 \\uD83D\\uDC36  ")))
                .andExpect(status().isUnauthorized());
        loginMvc.perform(request(MediaType.APPLICATION_JSON, loginBody("A cafe\\u0301 \\uD83D\\uDC36")))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void mapsResultToWebResponseWithoutExposingTokensInItsStringRepresentation() {
        LoginResponse response = LoginWebMapper.toResponse(new LoginResult("test-access-token", "test-refresh-token"));

        assertThat(response.accessToken()).isEqualTo("test-access-token");
        assertThat(response.refreshToken()).isEqualTo("test-refresh-token");
        assertThat(response.toString()).doesNotContain("test-access-token", "test-refresh-token");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "invalid", "203.0.113.9", "203.0.113.9, 203.0.113.10", "duplicate"})
    void acceptsRepeatedLoginsWithoutTrustingPeerOrIpHeaders(String clientIp) throws Exception {
        when(credentials.verify(LOGIN_ID, PASSWORD)).thenReturn(Optional.of(VERIFIED));
        when(signer.issue(ACCOUNT_UUID)).thenReturn("test-access-token");
        when(finalization.complete(VERIFIED))
                .thenReturn(new IssuedToken("test-refresh-token", "test-hash", Instant.EPOCH));

        for (int attempt = 0; attempt < 5; attempt++) {
            var request = request(MediaType.APPLICATION_JSON, VALID_BODY).with(servletRequest -> {
                servletRequest.setRemoteAddr("192.0.2.99");
                return servletRequest;
            });
            if (!clientIp.isEmpty()) {
                request.header("X-BFF-Internal-Key", "ignored");
                request.header("X-Client-IP", clientIp);
                if (clientIp.equals("duplicate")) {
                    request.header("X-Client-IP", "203.0.113.10");
                }
            }
            mvc.perform(request).andExpect(status().isOk())
                    .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                    .andExpect(header().doesNotExist(HttpHeaders.RETRY_AFTER))
                    .andExpect(jsonPath("$.data.accessToken").value("test-access-token"))
                    .andExpect(jsonPath("$.data.refreshToken").value("test-refresh-token"));
        }
        verify(credentials, times(5)).verify(LOGIN_ID, PASSWORD);
    }

    @Test
    void returnsNoTokensWhenMysqlLookupIsUnavailable() throws Exception {
        when(credentials.verify(LOGIN_ID, PASSWORD)).thenThrow(new LoginCredentialLookup.UnavailableException(
                new IllegalStateException("test MySQL outage")));

        assertUnavailable(mvc.perform(request(MediaType.APPLICATION_JSON, VALID_BODY)));
        verifyNoInteractions(signer, finalization);
    }

    @Test
    void returnsNoTokensOrRefreshStorageWhenSigningFails() throws Exception {
        when(credentials.verify(LOGIN_ID, PASSWORD)).thenReturn(Optional.of(VERIFIED));
        when(signer.issue(ACCOUNT_UUID)).thenThrow(new AccessTokenIssuer.UnavailableException(
                new IllegalStateException("test signing outage")));

        assertUnavailable(mvc.perform(request(MediaType.APPLICATION_JSON, VALID_BODY)));
        verifyNoInteractions(finalization);
    }

    @Test
    void returnsNoTokensWhenFinalizationFailsAfterSigning() throws Exception {
        when(credentials.verify(LOGIN_ID, PASSWORD)).thenReturn(Optional.of(VERIFIED));
        when(signer.issue(ACCOUNT_UUID)).thenReturn("test-access-token");
        when(finalization.complete(VERIFIED)).thenThrow(new LoginFinalization.UnavailableException(
                new IllegalStateException("test storage outage")));

        assertUnavailable(mvc.perform(request(MediaType.APPLICATION_JSON, VALID_BODY)));
        verify(finalization).complete(VERIFIED);
    }

    @Test
    void registersLoginOnlyWhenJwtIsEnabledWithoutTrustedPeerConfiguration() {
        var context = new ApplicationContextRunner().withUserConfiguration(LoginController.class)
                .withBean(LoginUseCase.class, () -> login)
                .withBean(ObjectMapper.class, () -> json);
        context.withPropertyValues("auth.login.jwt.enabled=false")
                .run(application -> assertThat(application).hasNotFailed().doesNotHaveBean(LoginController.class));
        context.withPropertyValues("auth.login.jwt.enabled=true")
                .run(application -> assertThat(application).hasNotFailed().hasSingleBean(LoginController.class));
    }

    private static MockHttpServletRequestBuilder request(MediaType mediaType, String body) {
        return post(PATH).contentType(mediaType).content(body);
    }

    private MockMvc withCredentialLookup(LoginCredentialLookup lookup, Argon2PasswordHashAdapter passwords) {
        var verifier = new LoginCredentialVerifier(lookup, passwords, passwords,
                mock(CompletePendingProfilePort.class));
        var service = new LoginService(verifier, signer, finalization);
        return MockMvcBuilders.standaloneSetup(new LoginController(service, json))
                .setControllerAdvice(new GlobalExceptionHandler()).build();
    }

    private static String loginBody(String escapedPassword) {
        return """
                {"loginId":"TestUser","password":"%s"}
                """.formatted(escapedPassword);
    }

    private static void assertUnavailable(ResultActions response) throws Exception {
        response.andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.errorCode").value("SERVICE_UNAVAILABLE"))
                .andExpect(jsonPath("$.data").doesNotHaveJsonPath())
                .andExpect(jsonPath("$.accessToken").doesNotHaveJsonPath())
                .andExpect(jsonPath("$.refreshToken").doesNotHaveJsonPath());
    }
}
