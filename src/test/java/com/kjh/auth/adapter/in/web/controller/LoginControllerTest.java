package com.kjh.auth.adapter.in.web.controller;

import com.kjh.auth.adapter.in.web.AuthRequestArgumentResolver;
import com.kjh.auth.adapter.in.web.exception.GlobalExceptionHandler;
import com.kjh.auth.adapter.in.web.mapper.LoginWebMapper;
import com.kjh.auth.adapter.in.web.vo.LoginResponseVo;
import com.kjh.auth.adapter.out.crypto.Argon2PasswordHashAdapter;
import com.kjh.auth.application.port.in.command.LoginUseCase;
import com.kjh.auth.application.port.in.dto.LoginResult;
import com.kjh.auth.application.port.out.AccessTokenIssuer;
import com.kjh.auth.application.port.out.LoginCredentialLookup;
import com.kjh.auth.application.port.out.LoginRateLimiter;
import com.kjh.auth.application.service.command.LoginCredentialVerifier.VerifiedCredentials;
import com.kjh.auth.application.service.command.LoginCredentialVerifier;
import com.kjh.auth.application.service.command.LoginFinalization;
import com.kjh.auth.application.service.command.LoginService;
import com.kjh.auth.application.service.command.RefreshTokenGenerator.IssuedToken;
import com.kjh.auth.domain.model.LoginId;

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
    private static final String PROXY_IP = "192.0.2.1";
    private static final String CLIENT_IP = "203.0.113.9";
    private static final String PASSWORD = "  Test password  ";
    private static final LoginId LOGIN_ID = new LoginId("TestUser");
    private static final UUID ACCOUNT_UUID = UUID.fromString("12c23385-4df6-4beb-bef5-3985e245f4e4");
    private static final VerifiedCredentials VERIFIED = new VerifiedCredentials(12, ACCOUNT_UUID, "test-hash", null);
    private static final String VALID_BODY = """
            {"loginId":"TestUser","password":"  Test password  "}
            """;

    private final LoginRateLimiter rateLimit = mock(LoginRateLimiter.class);
    private final LoginCredentialVerifier credentials = mock(LoginCredentialVerifier.class);
    private final AccessTokenIssuer signer = mock(AccessTokenIssuer.class);
    private final LoginFinalization finalization = mock(LoginFinalization.class);
    private final LoginUseCase login = new LoginService(rateLimit, credentials, signer, finalization);
    private final ObjectMapper json = JsonMapper.builder().build();
    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new LoginController(login, new LoginWebMapper(), PROXY_IP))
                .setCustomArgumentResolvers(new AuthRequestArgumentResolver(json))
            .setControllerAdvice(new GlobalExceptionHandler()).build();

    @Test
    void rejectsInvalidInputAfterCountingTrustedRequests() throws Exception {
        mvc.perform(request(MediaType.APPLICATION_JSON, "{"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errorCode").value("VALIDATION_FAILED"));
        mvc.perform(request(MediaType.APPLICATION_JSON, """
                        {"loginId":"bad","password":12}
                        """))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errorCode").value("VALIDATION_FAILED"));
        mvc.perform(request(MediaType.APPLICATION_JSON, " ".repeat(16 * 1024 + 1)))
                .andExpect(status().isPayloadTooLarge())
                .andExpect(jsonPath("$.errorCode").value("REQUEST_BODY_TOO_LARGE"));
        mvc.perform(request(MediaType.TEXT_PLAIN, VALID_BODY))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.errorCode").value("UNSUPPORTED_MEDIA_TYPE"));

        verify(rateLimit, times(4)).retryAfterSeconds(CLIENT_IP);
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

        verify(rateLimit).retryAfterSeconds(CLIENT_IP);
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
        LoginResponseVo response = new LoginWebMapper().toResponse(new LoginResult("test-access-token", "test-refresh-token"));

        assertThat(response.accessToken()).isEqualTo("test-access-token");
        assertThat(response.refreshToken()).isEqualTo("test-refresh-token");
        assertThat(response.toString()).doesNotContain("test-access-token", "test-refresh-token");
    }

    @Test
    void returnsNoTokensWhenRateLimitRedisIsUnavailable() throws Exception {
        when(rateLimit.retryAfterSeconds(CLIENT_IP)).thenThrow(new LoginRateLimiter.UnavailableException());

        assertUnavailable(mvc.perform(request(MediaType.APPLICATION_JSON, VALID_BODY)));
        verifyNoInteractions(credentials, signer, finalization);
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
    void disablesLoginWithJwtOffAndFailsStartupWithNoTrustedPeersWhenEnabled() {
        var context = new ApplicationContextRunner().withUserConfiguration(LoginController.class)
                .withBean(LoginWebMapper.class, LoginWebMapper::new)
                .withBean(LoginUseCase.class, () -> login)
                .withBean(ObjectMapper.class, () -> json)
                .withPropertyValues("auth.login.trusted-peers=");
        context.withPropertyValues("auth.login.jwt.enabled=false")
                .run(application -> assertThat(application).hasNotFailed().doesNotHaveBean(LoginController.class));
        context.withPropertyValues("auth.login.jwt.enabled=true")
                .run(application -> assertThat(application.getStartupFailure())
                        .hasRootCauseInstanceOf(IllegalArgumentException.class));
    }

    private static MockHttpServletRequestBuilder request(MediaType mediaType, String body) {
        return post(PATH).with(request -> {
            request.setRemoteAddr(PROXY_IP);
            return request;
        }).header("X-Client-IP", CLIENT_IP).contentType(mediaType).content(body);
    }

    private MockMvc withCredentialLookup(LoginCredentialLookup lookup, Argon2PasswordHashAdapter passwords) {
        var verifier = new LoginCredentialVerifier(lookup, passwords, passwords);
        var service = new LoginService(rateLimit, verifier, signer, finalization);
        return MockMvcBuilders.standaloneSetup(new LoginController(service, new LoginWebMapper(), PROXY_IP))
                .setCustomArgumentResolvers(new AuthRequestArgumentResolver(json))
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
