package com.kjh.auth.recovery.adapter.in.web;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.kjh.auth.account.domain.Email;
import com.kjh.auth.account.domain.LoginId;
import com.kjh.auth.common.adapter.in.web.GlobalExceptionHandler;
import com.kjh.auth.recovery.application.exception.LoginIdRecoveryException;
import com.kjh.auth.recovery.application.exception.PasswordResetException;
import com.kjh.auth.recovery.application.port.in.PasswordResetUseCase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.ObjectMapper;

class PasswordResetControllerTest {
    private static final String PATH = "/api/auth/password-reset/code";
    private static final String BODY = "{\"loginId\":\"guardian1\",\"email\":\"guardian@example.com\"}";
    private final PasswordResetUseCase reset = mock(PasswordResetUseCase.class);
    private MockMvc mvc;

    @BeforeEach
    void setup() {
        mvc = MockMvcBuilders.standaloneSetup(new PasswordResetController(reset, new ObjectMapper()))
                .setControllerAdvice(new GlobalExceptionHandler()).build();
    }

    @Test
    void acceptsAndNormalizesInputWithoutReturningAccountOrCode() throws Exception {
        String response = mvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isAccepted()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.code").value(202)).andReturn().getResponse().getContentAsString();
        verify(reset).countSendRequest();
        verify(reset).sendCode(new LoginId("guardian1"), new Email("guardian@example.com"));
        assertFalse(response.contains("guardian1"));
        assertFalse(response.contains("guardian@example.com"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "null", "[]", "{", "{} {}", "{\"loginId\":1}",
            "{\"loginId\":\"bad!\",\"email\":\"guardian@example.com\"}",
            "{\"loginId\":\"guardian1\",\"email\":null}",
            "{\"loginId\":\"guardian1\",\"email\":\"bad\"}"})
    void invalidInputIsCountedAndRejected(String body) throws Exception {
        mvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errorCode").value("VALIDATION_FAILED"));
        verify(reset).countSendRequest();
        verify(reset, never()).sendCode(any(), any());
    }

    @Test
    void globalLimitPrecedesBodyParsing() throws Exception {
        doThrow(new LoginIdRecoveryException(LoginIdRecoveryException.Error.RATE_LIMITED, 22))
                .when(reset).countSendRequest();
        mvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON).content("{"))
                .andExpect(status().isTooManyRequests()).andExpect(header().string("Retry-After", "22"))
                .andExpect(header().string("Cache-Control", "no-store"));
    }

    @Test
    void verifiesCodeAndReturnsNonCacheableResetToken() throws Exception {
        when(reset.verifyCode(any(), any(), eq("123456"))).thenReturn("test-reset-token");
        mvc.perform(post("/api/auth/password-reset/verify").contentType(MediaType.APPLICATION_JSON)
                        .content(BODY.replace("}", ",\"code\":\"123456\"}")))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.data.resetToken").value("test-reset-token"));
        verify(reset).countVerificationRequest();
    }

    @ParameterizedTest
    @ValueSource(strings = {"null", "123456", "\"12345\"", "\"1234567\"", "\"abcdef\""})
    void verificationRequiresSixDigitString(String code) throws Exception {
        mvc.perform(post("/api/auth/password-reset/verify").contentType(MediaType.APPLICATION_JSON)
                        .content(BODY.replace("}", ",\"code\":" + code + "}")))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errorCode").value("VALIDATION_FAILED"));
        verify(reset).countVerificationRequest();
        verify(reset, never()).verifyCode(any(), any(), anyString());
    }

    @Test
    void invalidVerificationHasSamePublicErrorAndNoToken() throws Exception {
        when(reset.verifyCode(any(), any(), anyString())).thenThrow(
                new PasswordResetException(PasswordResetException.Error.INVALID_RESET_CODE));
        mvc.perform(post("/api/auth/password-reset/verify").contentType(MediaType.APPLICATION_JSON)
                        .content(BODY.replace("}", ",\"code\":\"123456\"}")))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errorCode").value("INVALID_RESET_CODE"))
                .andExpect(jsonPath("$.data.resetToken").doesNotExist());
    }

    @Test
    void confirmsUsingOnlyResetTokenAndPasswordFields() throws Exception {
        mvc.perform(post("/api/auth/password-reset/confirm").contentType(MediaType.APPLICATION_JSON).content(
                        "{\"resetToken\":\"test-token\",\"password\":\"new-password-123\","
                                + "\"passwordConfirm\":\"new-password-123\",\"accountId\":\"ignored\"}"))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.data.message").value("비밀번호가 재설정되었습니다. 다시 로그인해 주세요."))
                .andExpect(jsonPath("$.data.resetToken").doesNotExist());
        verify(reset).countResetRequest();
        verify(reset).resetPassword("test-token", "new-password-123", "new-password-123");
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"resetToken\":1}",
            "{\"resetToken\":\"token\",\"password\":null}",
            "{\"resetToken\":\"token\",\"password\":\"new-password-123\",\"passwordConfirm\":1}"})
    void confirmRequiresStringsBeforeUseCase(String body) throws Exception {
        mvc.perform(post("/api/auth/password-reset/confirm").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errorCode").value("VALIDATION_FAILED"));
        verify(reset).countResetRequest();
        verify(reset, never()).resetPassword(anyString(), anyString(), anyString());
    }

    @Test
    void confirmReturnsSpecificInvalidTokenAndPasswordErrors() throws Exception {
        for (var error : new PasswordResetException.Error[]{PasswordResetException.Error.INVALID_RESET_TOKEN,
                PasswordResetException.Error.INVALID_PASSWORD}) {
            doThrow(new PasswordResetException(error)).when(reset).resetPassword(anyString(), anyString(), anyString());
            mvc.perform(post("/api/auth/password-reset/confirm").contentType(MediaType.APPLICATION_JSON).content(
                            "{\"resetToken\":\"test-token\",\"password\":\"new-password-123\","
                                    + "\"passwordConfirm\":\"new-password-123\"}"))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errorCode").value(error.name()))
                    .andExpect(header().string("Cache-Control", "no-store"));
        }
    }
}
