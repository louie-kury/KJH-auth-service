package com.kjh.auth.login.adapter.in.web;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.kjh.auth.common.adapter.in.web.GlobalExceptionHandler;
import com.kjh.auth.login.application.port.in.BffSessionUseCase;
import com.kjh.auth.login.application.port.out.AccessTokenVerifier;
import com.kjh.auth.login.application.port.out.BffSessionStorePort;
import com.kjh.auth.login.application.port.out.SessionStorePort;
import com.kjh.auth.login.domain.BffSession;
import java.net.URI;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.ObjectMapper;

class BffSessionControllerTest {
    private static final String PATH = "/api/auth/bff-sessions";
    private static final String KEY = "test-only-bff-internal-key-0000000000";
    private static final String OLD_KEY = "test-only-bff-previous-key-0000000000";
    private static final String ID = "A".repeat(43);
    private static final UUID ACCOUNT = UUID.fromString("11111111-1111-4111-8111-111111111111");
    private static final String CREATE = """
            {"accessToken":"access","refreshToken":"%s","user":{
              "id":"%s","email":"test@example.test","name":"회원","profileImageUrl":""}}
            """.formatted(ID, ACCOUNT);
    private static final String LOOKUP = "{\"sessionId\":\"" + ID + "\"}";
    private final BffSessionUseCase sessions = mock(BffSessionUseCase.class);
    private MockMvc mvc;

    @BeforeEach
    void setup() {
        var json = new ObjectMapper();
        mvc = MockMvcBuilders.standaloneSetup(new BffSessionController(sessions, json))
                .setControllerAdvice(new GlobalExceptionHandler())
                .addFilters(new SessionCallerFilter(KEY, OLD_KEY, json)).build();
    }

    @Test
    void createsReadsAndDeletesWithNoStoreAndWithoutTokensInCreationResponse() throws Exception {
        when(sessions.create(eq("access"), eq(ID), any()))
                .thenReturn(new BffSessionUseCase.CreatedSession(ID, 2000000000));
        mvc.perform(post(PATH).header("X-Auth-Internal-Key", KEY)
                        .contentType(MediaType.APPLICATION_JSON).content(CREATE))
                .andExpect(status().isCreated()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.data.sessionId").value(ID))
                .andExpect(jsonPath("$.data.expiresAt").value(2000000000))
                .andExpect(jsonPath("$.data.accessToken").doesNotExist());
        when(sessions.read(ID)).thenReturn(Optional.of(new BffSession("access", ID, 2000000000,
                new BffSession.User(ACCOUNT, "test@example.test", "회원", ""))));
        mvc.perform(post(PATH + "/read").header("X-Auth-Internal-Key", KEY)
                        .contentType(MediaType.APPLICATION_JSON).content(LOOKUP))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.data.accessToken").value("access"))
                .andExpect(jsonPath("$.data.user.id").value(ACCOUNT.toString()));
        for (int attempt = 0; attempt < 2; attempt++) {
            mvc.perform(post(PATH + "/delete").header("X-Auth-Internal-Key", KEY)
                            .contentType(MediaType.APPLICATION_JSON).content(LOOKUP))
                    .andExpect(status().isNoContent()).andExpect(header().string("Cache-Control", "no-store"));
        }
        verify(sessions, times(2)).delete(ID);
    }

    @Test
    void authenticatesAllOperationsAndNormalizedPathVariantsBeforeUseCase() throws Exception {
        for (String path : new String[]{PATH, PATH + "/read", PATH + "/delete",
                PATH + ";x=1", "/api/auth/%62ff-sessions", PATH + "/read;x=1"}) {
            mvc.perform(post(URI.create(path)).contentType(MediaType.APPLICATION_JSON).content("{}"))
                    .andExpect(status().isForbidden()).andExpect(header().string("Cache-Control", "no-store"));
            mvc.perform(post(URI.create(path)).header("X-Auth-Internal-Key", "wrong"))
                    .andExpect(status().isForbidden());
        }
        mvc.perform(post(PATH).header("X-Auth-Internal-Key", KEY, KEY)).andExpect(status().isForbidden());
        mvc.perform(get(PATH + "/read").header("X-Auth-Internal-Key", KEY))
                .andExpect(status().isMethodNotAllowed());
        verifyNoInteractions(sessions);
    }

    @Test
    void distinguishesMissingFromInvalidTokenAndInfrastructureFailures() throws Exception {
        when(sessions.read(ID)).thenReturn(Optional.empty());
        mvc.perform(post(PATH + "/read").header("X-Auth-Internal-Key", OLD_KEY)
                        .contentType(MediaType.APPLICATION_JSON).content(LOOKUP))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.errorCode").value("BFF_SESSION_NOT_FOUND"));
        when(sessions.create(anyString(), anyString(), any()))
                .thenThrow(new AccessTokenVerifier.InvalidAccessTokenException());
        mvc.perform(post(PATH).header("X-Auth-Internal-Key", KEY)
                        .contentType(MediaType.APPLICATION_JSON).content(CREATE))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.errorCode").value("ACCESS_TOKEN_INVALID"));
        for (RuntimeException error : new RuntimeException[]{new BffSessionStorePort.UnavailableException(),
                new SessionStorePort.UnavailableException()}) {
            doThrow(error).when(sessions).read(ID);
            mvc.perform(post(PATH + "/read").header("X-Auth-Internal-Key", KEY)
                            .contentType(MediaType.APPLICATION_JSON).content(LOOKUP))
                    .andExpect(status().isServiceUnavailable())
                    .andExpect(jsonPath("$.errorCode").value("SERVICE_UNAVAILABLE"))
                    .andExpect(header().string("Cache-Control", "no-store"));
        }
    }

    @Test
    void validatesBodyTypesLengthsCanonicalIdsAndRequestLimits() throws Exception {
        for (String body : new String[]{"{}", "null", "[]", "{", "{}{}",
                CREATE.replace("\"access\"", "null"), CREATE.replace(ACCOUNT.toString(), "bad-id"),
                CREATE.replace("test@example.test", "not-an-email"),
                CREATE.replace("\"name\":\"회원\"", "\"name\":123"), CREATE.replace(ID, "short"),
                CREATE.replace("\"access\"", "\"" + "x".repeat(8193) + "\"")}) {
            mvc.perform(post(PATH).header("X-Auth-Internal-Key", KEY)
                            .contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest());
        }
        for (String id : new String[]{"short", "A".repeat(42) + "B", ID + "A"}) {
            mvc.perform(post(PATH + "/read").header("X-Auth-Internal-Key", KEY)
                            .contentType(MediaType.APPLICATION_JSON).content("{\"sessionId\":\"" + id + "\"}"))
                    .andExpect(status().isBadRequest());
        }
        mvc.perform(post(PATH).header("X-Auth-Internal-Key", KEY)
                        .contentType(MediaType.TEXT_PLAIN).content(CREATE))
                .andExpect(status().isUnsupportedMediaType());
        mvc.perform(post(PATH).header("X-Auth-Internal-Key", KEY)
                        .contentType(MediaType.APPLICATION_JSON).content(" ".repeat(16 * 1024 + 1)))
                .andExpect(status().is(413));
        verifyNoInteractions(sessions);
    }
}
