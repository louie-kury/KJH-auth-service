package com.kjh.auth.login.adapter.in.web;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.kjh.auth.common.adapter.in.web.GlobalExceptionHandler;
import com.kjh.auth.login.application.port.in.LogoutUseCase;
import com.kjh.auth.login.application.port.in.SessionCheckUseCase;
import com.kjh.auth.login.application.port.out.SessionStorePort;
import com.kjh.auth.login.domain.SessionStatus;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.ObjectMapper;

class SessionControllerTest {
    private static final String KEY = "test-only-internal-key-00000000000000";
    private static final String OLD_KEY = "test-only-previous-key-00000000000000";
    private static final String TOKEN = "A".repeat(43);
    private final LogoutUseCase logout = mock(LogoutUseCase.class);
    private final SessionCheckUseCase sessions = mock(SessionCheckUseCase.class);
    private MockMvc mvc;

    @BeforeEach
    void setup() {
        var json = new ObjectMapper();
        mvc = MockMvcBuilders.standaloneSetup(new LogoutController(logout, json),
                        new SessionController(sessions, json))
                .setControllerAdvice(new GlobalExceptionHandler())
                .addFilters(new SessionCallerFilter(KEY, OLD_KEY, json)).build();
    }

    @Test
    void logoutUsesOnlyRefreshTokenAndReturnsNoStoreSuccess() throws Exception {
        mvc.perform(post("/api/auth/logout")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"refreshToken\":\"" + TOKEN + "\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(200))
                .andExpect(header().string("Cache-Control", "no-store"));
        verify(logout).logout(TOKEN);
    }

    @Test
    void rejectsMissingWrongAndDuplicateCallerKeysBeforeUseCase() throws Exception {
        mvc.perform(post("/internal/auth/sessions/check").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.errorCode").value("REQUEST_SOURCE_UNTRUSTED"))
                .andExpect(header().string("Cache-Control", "no-store"));
        mvc.perform(post("/internal/auth/sessions/check").header("X-Auth-Internal-Key", "wrong"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/internal/auth/sessions/check").header("X-Auth-Internal-Key", KEY, KEY))
                .andExpect(status().isForbidden());
        verifyNoInteractions(logout, sessions);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/internal/auth/sessions/check;x=1", "/internal/%61uth/sessions/check",
            "/internal/auth/sessions/check/"})
    void pathVariantsCannotBypassCallerAuthentication(String path) throws Exception {
        mvc.perform(post(java.net.URI.create(path))).andExpect(status().isForbidden());
        verifyNoInteractions(logout, sessions);
    }

    @Test
    void acceptsPreviousKeyDuringRotation() throws Exception {
        UUID account = UUID.randomUUID();
        UUID session = UUID.randomUUID();
        when(sessions.check(account, session)).thenReturn(SessionStatus.ACTIVE);
        mvc.perform(post("/internal/auth/sessions/check").header("X-Auth-Internal-Key", OLD_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"accountId\":\"" + account + "\",\"sessionId\":\"" + session + "\"}"))
                .andExpect(status().isOk());
    }

    @ParameterizedTest
    @ValueSource(strings = {"wrong", KEY, OLD_KEY})
    void logoutDoesNotAuthenticateUsingInternalKeyHeaders(String key) throws Exception {
        mvc.perform(post("/api/auth/logout").header("X-Auth-Internal-Key", key)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"refreshToken\":\"" + TOKEN + "\"}"))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"));
        mvc.perform(post("/api/auth/logout").header("X-Auth-Internal-Key", key, key)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"refreshToken\":\"" + TOKEN + "\"}"))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"));
        verify(logout, times(2)).logout(TOKEN);
    }

    @ParameterizedTest
    @CsvSource({"GET,405", "HEAD,405", "PUT,405", "PATCH,405", "DELETE,405", "OPTIONS,200"})
    void otherLogoutMethodsRetainMvcRouting(String method, int status) throws Exception {
        mvc.perform(request(HttpMethod.valueOf(method), "/api/auth/logout"))
                .andExpect(status().is(status));
        verifyNoInteractions(logout, sessions);
    }

    @ParameterizedTest
    @CsvSource({"/api/auth/logout;x=1,400", "/api/auth/%6cogout,400", "/api/auth/logout/,404"})
    void logoutPathVariantsRetainMvcRouting(String path, int status) throws Exception {
        mvc.perform(post(java.net.URI.create(path)).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().is(status));
        verifyNoInteractions(logout, sessions);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "null", "[]", "{", "{}{}", "{\"refreshToken\":null}",
            "{\"refreshToken\":123}", "{\"refreshToken\":\"short\"}"})
    void rejectsMalformedBodiesWithoutCallingLogout(String body) throws Exception {
        mvc.perform(post("/api/auth/logout")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errorCode").value("VALIDATION_FAILED"))
                .andExpect(header().string("Cache-Control", "no-store"));
        verifyNoInteractions(logout);
    }

    @Test
    void rejectsNonCanonicalAndOverlongTokens() throws Exception {
        for (String token : new String[]{"A".repeat(42) + "B", TOKEN + "A", "A".repeat(42) + "+"}) {
            mvc.perform(post("/api/auth/logout")
                            .contentType(MediaType.APPLICATION_JSON).content("{\"refreshToken\":\"" + token + "\"}"))
                    .andExpect(status().isBadRequest());
        }
        verifyNoInteractions(logout);
    }

    @Test
    void enforcesMediaTypeAndActualBodySize() throws Exception {
        mvc.perform(post("/api/auth/logout")
                        .contentType(MediaType.TEXT_PLAIN).content("{}"))
                .andExpect(status().isUnsupportedMediaType());
        mvc.perform(post("/api/auth/logout")
                        .contentType(MediaType.APPLICATION_JSON).content(" ".repeat(16 * 1024 + 1)))
                .andExpect(status().is(413)).andExpect(jsonPath("$.errorCode").value("REQUEST_BODY_TOO_LARGE"));
        verifyNoInteractions(logout);
    }

    @Test
    void storageFailureReturns503InsteadOfSuccess() throws Exception {
        doThrow(new SessionStorePort.UnavailableException()).when(logout).logout(TOKEN);
        mvc.perform(post("/api/auth/logout")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"refreshToken\":\"" + TOKEN + "\"}"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.errorCode").value("SERVICE_UNAVAILABLE"))
                .andExpect(header().string("Cache-Control", "no-store"));
    }

    @Test
    void activeAndInactiveChecksBothReturn200AndStorageFailure503() throws Exception {
        UUID account = UUID.randomUUID();
        UUID session = UUID.randomUUID();
        String body = "{\"accountId\":\"" + account + "\",\"sessionId\":\"" + session + "\"}";
        when(sessions.check(account, session)).thenReturn(SessionStatus.ACTIVE, SessionStatus.SESSION_LOGGED_OUT)
                .thenThrow(new SessionStorePort.UnavailableException());
        mvc.perform(post("/internal/auth/sessions/check").header("X-Auth-Internal-Key", KEY)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.active").value(true))
                .andExpect(header().string("Cache-Control", "no-store"));
        mvc.perform(post("/internal/auth/sessions/check").header("X-Auth-Internal-Key", KEY)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.active").value(false))
                .andExpect(jsonPath("$.data.reason").value("SESSION_LOGGED_OUT"));
        mvc.perform(post("/internal/auth/sessions/check").header("X-Auth-Internal-Key", KEY)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isServiceUnavailable());
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"accountId\":\"1-1-1-1-1\",\"sessionId\":\"bad\"}",
            "{\"accountId\":123,\"sessionId\":null}"})
    void rejectsInvalidSessionIdentifiers(String body) throws Exception {
        mvc.perform(post("/internal/auth/sessions/check").header("X-Auth-Internal-Key", KEY)
                        .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isBadRequest());
        verifyNoInteractions(sessions);
    }

    @Test
    void requiresStrongConfiguredKeyAndDoesNotProtectExistingLogin() throws Exception {
        assertThrows(IllegalArgumentException.class, () -> new SessionCallerFilter("", "", new ObjectMapper()));
        assertThrows(IllegalArgumentException.class, () -> new SessionCallerFilter(KEY, "short", new ObjectMapper()));
        var request = new org.springframework.mock.web.MockHttpServletRequest("POST", "/api/auth/login");
        assertTrue(new SessionCallerFilter(KEY, "", new ObjectMapper()).shouldNotFilter(request));
    }
}
