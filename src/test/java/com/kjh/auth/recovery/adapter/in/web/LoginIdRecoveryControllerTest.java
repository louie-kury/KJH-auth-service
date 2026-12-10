package com.kjh.auth.recovery.adapter.in.web;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.kjh.auth.common.adapter.in.web.GlobalExceptionHandler;
import com.kjh.auth.recovery.application.exception.LoginIdRecoveryException;
import com.kjh.auth.recovery.application.exception.LoginIdRecoveryException.Error;
import com.kjh.auth.recovery.application.port.out.LoginIdEmailSender;
import com.kjh.auth.recovery.application.port.out.RecoveryAccountLookup;
import com.kjh.auth.recovery.application.port.out.RecoveryRequestLimiter;
import com.kjh.auth.recovery.application.service.LoginIdRecoveryService;
import com.kjh.auth.account.domain.Email;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.ObjectMapper;

class LoginIdRecoveryControllerTest {
    private final RecoveryAccountLookup accounts = mock(RecoveryAccountLookup.class);
    private final LoginIdEmailSender sender = mock(LoginIdEmailSender.class);
    private final RecoveryRequestLimiter limiter = mock(RecoveryRequestLimiter.class);
    private MockMvc mvc;
    private static final String PATH = "/api/auth/find-login-id";
    private static final String BODY = "{\"email\":\"guardian@example.com\"}";
    private final Email email = new Email("guardian@example.com");

    @BeforeEach
    void setup() {
        mvc = MockMvcBuilders.standaloneSetup(new LoginIdRecoveryController(
                        new LoginIdRecoveryService(accounts, sender, limiter), new ObjectMapper()))
                .setControllerAdvice(new GlobalExceptionHandler()).build();
    }

    @Test
    void registeredMissingAndDeliveryFailureHaveIdenticalResponses() throws Exception {
        when(accounts.findLoginId(email)).thenReturn(Optional.of("guardian"));
        String registered = accepted();
        when(accounts.findLoginId(email)).thenReturn(Optional.empty());
        assertEquals(registered, accepted());
        when(accounts.findLoginId(email)).thenReturn(Optional.of("guardian"));
        doThrow(new LoginIdRecoveryException(Error.SERVICE_UNAVAILABLE, 0)).when(sender).send(email, "guardian");
        assertEquals(registered, accepted());
        assertFalse(registered.contains("guardian"));
    }

    private String accepted() throws Exception {
        return mvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isAccepted()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.code").value(202))
                .andExpect(jsonPath("$.data.message").value("입력한 이메일로 가입된 계정이 있으면 아이디를 보내드립니다."))
                .andReturn().getResponse().getContentAsString();
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "null", "[]", "{\"email\":1}", "{\"email\":\"bad\"}",
            "{\"email\":null}", "{", "{} {}"})
    void invalidBodyIsCountedAndRejected(String body) throws Exception {
        mvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errorCode").value("VALIDATION_FAILED"));
        verify(limiter).countGlobalRequest();
        verifyNoInteractions(accounts, sender);
        verify(limiter, never()).countEmailRequest(any());
    }

    @Test
    void globalLimitRunsBeforeParsingAndReturnsRetryAfter() throws Exception {
        doThrow(new LoginIdRecoveryException(Error.RATE_LIMITED, 23)).when(limiter).countGlobalRequest();
        mvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON).content("{"))
                .andExpect(status().isTooManyRequests()).andExpect(header().string("Retry-After", "23"))
                .andExpect(jsonPath("$.errorCode").value("RATE_LIMITED"));
        verifyNoInteractions(accounts, sender);
    }

    @Test
    void emailLimitAlsoAppliesToUnregisteredEmail() throws Exception {
        doThrow(new LoginIdRecoveryException(Error.RATE_LIMITED, 60)).when(limiter).countEmailRequest(email);
        mvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isTooManyRequests()).andExpect(header().string("Retry-After", "60"));
        verifyNoInteractions(accounts, sender);
    }

    @Test
    void storageFailureReturnsUnavailable() throws Exception {
        when(accounts.findLoginId(email)).thenThrow(new LoginIdRecoveryException(Error.SERVICE_UNAVAILABLE, 0));
        mvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.errorCode").value("SERVICE_UNAVAILABLE"));
        verifyNoInteractions(sender);
    }

    @Test
    void unsupportedAndOversizedBodiesUseExistingContract() throws Exception {
        mvc.perform(post(PATH).contentType(MediaType.TEXT_PLAIN).content(BODY))
                .andExpect(status().isUnsupportedMediaType());
        mvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON).content(" ".repeat(16385)))
                .andExpect(status().is(413));
        verifyNoInteractions(accounts, sender);
    }
}
