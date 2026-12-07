package com.kjh.auth.signup.adapter.in.web;

import com.kjh.auth.common.adapter.in.web.GlobalExceptionHandler;

import com.jayway.jsonpath.JsonPath;
import com.kjh.auth.signup.application.exception.EmailVerificationException;
import com.kjh.auth.signup.application.exception.CaregiverSignupException;
import com.kjh.auth.signup.application.exception.EmailVerificationException.Error;
import com.kjh.auth.signup.application.port.in.SignupEmailVerificationUseCase;
import com.kjh.auth.account.domain.Email;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

class SignupEmailVerificationControllerTest {
    private static final String REVOKE_PATH = "/api/auth/signup/email/proof/revoke";
    private static final String PROOF = "A".repeat(43);
    private SignupEmailVerificationUseCase service;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        service = mock(SignupEmailVerificationUseCase.class);
        mvc = MockMvcBuilders.standaloneSetup(new SignupEmailVerificationController(
                service, JsonMapper.builder().build()))
                .setControllerAdvice(new GlobalExceptionHandler()).build();
    }

    @Test
    void revocationReturnsWrappedSuccessAndNoStore() throws Exception {
        var response = mvc.perform(post(REVOKE_PATH).contentType("application/json")
                .content("{\"emailVerificationProof\":\"" + PROOF + "\"}"))
                .andReturn().getResponse();

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(JsonPath.<Integer>read(response.getContentAsString(), "$.code")).isEqualTo(200);
        assertThat(JsonPath.<Object>read(response.getContentAsString(), "$.data")).isNull();
        verify(service).revokeProof(PROOF);
    }

    @Test
    void revocationRejectsMissingAndNonStringProofsWithAFieldError() throws Exception {
        for (String body : List.of("{}", "{\"emailVerificationProof\":null}",
                "{\"emailVerificationProof\":123}")) {
            var response = mvc.perform(post(REVOKE_PATH).contentType("application/json").content(body))
                    .andReturn().getResponse();
            assertThat(response.getStatus()).isEqualTo(400);
            assertThat(JsonPath.<String>read(response.getContentAsString(), "$.errorCode"))
                    .isEqualTo("VALIDATION_FAILED");
            assertThat(JsonPath.<String>read(response.getContentAsString(), "$.details[0].field"))
                    .isEqualTo("emailVerificationProof");
        }
        verifyNoInteractions(service);
    }

    @Test
    void revocationPreservesMalformedProofErrorContract() throws Exception {
        doThrow(new CaregiverSignupException(CaregiverSignupException.Error.EMAIL_VERIFICATION_PROOF_INVALID))
                .when(service).revokeProof(PROOF);
        var response = mvc.perform(post(REVOKE_PATH).contentType("application/json")
                .content("{\"emailVerificationProof\":\"" + PROOF + "\"}"))
                .andReturn().getResponse();
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(JsonPath.<String>read(response.getContentAsString(), "$.errorCode"))
                .isEqualTo("EMAIL_VERIFICATION_PROOF_INVALID");
        assertThat(response.getContentAsString()).doesNotContain(PROOF, "details");
    }

    @Test
    void revocationReportsTheActualRedisUnavailableExceptionAs503() throws Exception {
        doThrow(new EmailVerificationException(Error.SERVICE_UNAVAILABLE)).when(service).revokeProof(PROOF);
        var response = mvc.perform(post(REVOKE_PATH).contentType("application/json")
                .content("{\"emailVerificationProof\":\"" + PROOF + "\"}"))
                .andReturn().getResponse();
        assertThat(response.getStatus()).isEqualTo(503);
        assertThat(JsonPath.<String>read(response.getContentAsString(), "$.errorCode"))
                .isEqualTo("SERVICE_UNAVAILABLE");
        assertThat(response.getContentAsString()).doesNotContain(PROOF, "details");
    }

    @Test
    void revocationRejectsInvalidBodiesBeforeCallingService() throws Exception {
        var malformed = mvc.perform(post(REVOKE_PATH).contentType("application/json").content("[]"))
                .andReturn().getResponse();
        assertThat(malformed.getStatus()).isEqualTo(400);
        var unsupported = mvc.perform(post(REVOKE_PATH).contentType("text/plain").content("{}"))
                .andReturn().getResponse();
        assertThat(unsupported.getStatus()).isEqualTo(415);
        var oversized = mvc.perform(post(REVOKE_PATH).contentType("application/json").content(" ".repeat(16385)))
                .andReturn().getResponse();
        assertThat(oversized.getStatus()).isEqualTo(413);
        verifyNoInteractions(service);
    }

    @Test
    void returnsDuplicateAndUnavailableErrorsForBothActions() throws Exception {
        for (Error error : List.of(Error.EMAIL_ALREADY_EXISTS, Error.SERVICE_UNAVAILABLE)) {
            doThrow(new EmailVerificationException(error)).when(service).sendCode(any());
            doThrow(new EmailVerificationException(error)).when(service).verifyCode(any(), anyString());
            for (String action : List.of("code", "verify")) {
                var response = mvc.perform(post("/api/auth/signup/email/" + action)
                        .contentType("application/json")
                        .content("{\"email\":\"user@example.com\",\"code\":\"123456\"}"))
                        .andReturn().getResponse();
                int status = error == Error.EMAIL_ALREADY_EXISTS ? 409 : 503;
                assertThat(response.getStatus()).isEqualTo(status);
                assertThat(JsonPath.<Integer>read(response.getContentAsString(), "$.code")).isEqualTo(status);
                assertThat(JsonPath.<String>read(response.getContentAsString(), "$.errorCode"))
                        .isEqualTo(error.name());
                if (error == Error.EMAIL_ALREADY_EXISTS) {
                    assertThat(JsonPath.<String>read(response.getContentAsString(), "$.message"))
                            .isEqualTo("이미 사용 중인 이메일입니다. 다른 이메일을 입력해 주세요.");
                }
                assertThat(response.getContentAsString()).doesNotContain("details");
                assertThat(response.getHeader("Retry-After")).isNull();
            }
        }
    }

    @Test
    void getRequestsPreserveMethodNotAllowedAndAllowHeader() throws Exception {
        for (String action : List.of("code", "verify")) {
            var response = mvc.perform(get("/api/auth/signup/email/" + action))
                    .andReturn().getResponse();
            assertThat(response.getStatus()).isEqualTo(405);
            assertThat(response.getHeader("Allow")).isEqualTo("POST");
        }
    }

    @Test
    void wrapsSendAndVerificationSuccess() throws Exception {
        var sent = mvc.perform(post("/api/auth/signup/email/code")
                .contentType("application/json").content("{\"email\":\"user@example.com\"}"))
                .andReturn().getResponse();
        assertThat(sent.getStatus()).isEqualTo(202);
        assertThat(JsonPath.<Integer>read(sent.getContentAsString(), "$.code")).isEqualTo(202);
        assertThat(JsonPath.<Object>read(sent.getContentAsString(), "$.data")).isNull();
        when(service.verifyCode(new Email("user@example.com"), "012345")).thenReturn("proof");
        var verified = mvc.perform(post("/api/auth/signup/email/verify")
                .contentType("application/json")
                .content("{\"email\":\"user@example.com\",\"code\":\"012345\"}"))
                .andReturn().getResponse();
        assertThat(verified.getStatus()).isEqualTo(200);
        assertThat(JsonPath.<Integer>read(verified.getContentAsString(), "$.code")).isEqualTo(200);
        assertThat(JsonPath.<String>read(verified.getContentAsString(), "$.data.emailVerificationProof"))
                .isEqualTo("proof");
        assertThat(verified.getHeader("Cache-Control")).isEqualTo("no-store");
    }

    @Test
    void collectsAllInvalidFieldsWithoutEchoingValues() throws Exception {
        var response = mvc.perform(post("/api/auth/signup/email/verify")
                .contentType("application/json").content("{\"email\":\"bad\",\"code\":\"secret\"}"))
                .andReturn().getResponse();
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(JsonPath.<String>read(response.getContentAsString(), "$.errorCode"))
                .isEqualTo("VALIDATION_FAILED");
        List<Map<String, Object>> details = JsonPath.read(response.getContentAsString(), "$.details");
        assertThat(details).extracting(detail -> detail.get("field")).containsExactlyInAnyOrder("email", "code");
        assertThat(response.getContentAsString()).doesNotContain("rejectedValue", "secret");
        verify(service, never()).verifyCode(any(), anyString());
    }

    @Test
    void includesDetailsForASingleFieldButNotMalformedJson() throws Exception {
        var fieldError = mvc.perform(post("/api/auth/signup/email/code")
                .contentType("application/json").content("{}" )).andReturn().getResponse();
        assertThat(JsonPath.<List<?>>read(fieldError.getContentAsString(), "$.details")).hasSize(1);
        var malformed = mvc.perform(post("/api/auth/signup/email/verify")
                .contentType("application/json").content("{" )).andReturn().getResponse();
        assertThat(malformed.getStatus()).isEqualTo(400);
        assertThat(malformed.getContentAsString()).doesNotContain("details");
        verify(service).countVerificationRequest();
        org.mockito.Mockito.verifyNoMoreInteractions(service);
    }

    @Test
    void returnsBusinessErrorsAndRetryHeader() throws Exception {
        doThrow(new EmailVerificationException(Error.RATE_LIMITED, 60)).when(service).sendCode(any());
        var response = mvc.perform(post("/api/auth/signup/email/code")
                .contentType("application/json").content("{\"email\":\"user@example.com\"}"))
                .andReturn().getResponse();
        assertThat(response.getStatus()).isEqualTo(429);
        assertThat(response.getHeader("Retry-After")).isEqualTo("60");
        assertThat(JsonPath.<Integer>read(response.getContentAsString(), "$.code")).isEqualTo(429);
        assertThat(JsonPath.<String>read(response.getContentAsString(), "$.errorCode")).isEqualTo("RATE_LIMITED");
        assertThat(response.getContentAsString()).doesNotContain("details");
    }

    @Test
    void returnsConsistentUnsupportedMediaTypeErrors() throws Exception {
        for (String action : List.of("code", "verify")) {
            var response = mvc.perform(post("/api/auth/signup/email/" + action)
                    .contentType("text/plain").content("input")).andReturn().getResponse();
            assertThat(response.getStatus()).isEqualTo(415);
            assertThat(JsonPath.<Integer>read(response.getContentAsString(), "$.code")).isEqualTo(415);
            assertThat(JsonPath.<String>read(response.getContentAsString(), "$.errorCode"))
                    .isEqualTo("UNSUPPORTED_MEDIA_TYPE");
        }
    }

    @Test
    void unexpectedFailureReturnsSafeCommonError() throws Exception {
        doThrow(new IllegalStateException("sensitive internal detail"))
                .when(service).sendCode(any());
        var response = mvc.perform(post("/api/auth/signup/email/code")
                .contentType("application/json").content("{\"email\":\"user@example.com\"}"))
                .andReturn().getResponse();
        assertThat(response.getStatus()).isEqualTo(500);
        assertThat(JsonPath.<Integer>read(response.getContentAsString(), "$.code")).isEqualTo(500);
        assertThat(JsonPath.<String>read(response.getContentAsString(), "$.errorCode")).isNotBlank();
        assertThat(JsonPath.<String>read(response.getContentAsString(), "$.message")).isNotBlank();
        assertThat(response.getContentAsString()).doesNotContain("sensitive internal detail", "IllegalStateException");
    }

    @Test
    void explainsEachEmailSendPolicyAndPreservesRetryAfter() throws Exception {
        for (Error error : List.of(Error.EMAIL_RESEND_COOLDOWN, Error.EMAIL_SEND_LIMIT_EXCEEDED)) {
            doThrow(new EmailVerificationException(error, 60)).when(service).sendCode(any());
            var response = mvc.perform(post("/api/auth/signup/email/code")
                    .contentType("application/json").content("{\"email\":\"user@example.com\"}"))
                    .andReturn().getResponse();
            assertThat(response.getStatus()).isEqualTo(429);
            assertThat(response.getHeader("Retry-After")).isEqualTo("60");
            assertThat(JsonPath.<String>read(response.getContentAsString(), "$.errorCode"))
                    .isEqualTo(error.name());
            String expectedMessage = error == Error.EMAIL_RESEND_COOLDOWN
                    ? "인증번호는 60초 간격으로 요청할 수 있습니다."
                    : "이메일별 인증번호 발송은 최근 1시간에 최대 5회까지 가능합니다.";
            assertThat(JsonPath.<String>read(response.getContentAsString(), "$.message"))
                    .isEqualTo(expectedMessage);
        }
    }
    @Test
    void allActionsIgnoreMissingMalformedAndDuplicateIpHeadersAndRemoteAddresses() throws Exception {
        when(service.verifyCode(new Email("user@example.com"), "123456")).thenReturn(PROOF);
        for (String path : List.of("code", "verify", "proof/revoke")) {
            for (boolean includeHeaders : List.of(false, true)) {
                var request = post("/api/auth/signup/email/" + path)
                        .with(peer -> { peer.setRemoteAddr("invalid-peer"); return peer; })
                        .contentType("application/json")
                        .content("{\"email\":\"user@example.com\",\"code\":\"123456\",\"emailVerificationProof\":\"" + PROOF + "\"}");
                if (includeHeaders) {
                    request.header("X-Client-IP", "forged-address", "192.0.2.1");
                }
                assertThat(mvc.perform(request).andReturn().getResponse().getStatus())
                        .isEqualTo(path.equals("code") ? 202 : 200);
            }
        }
        verify(service, org.mockito.Mockito.times(2)).sendCode(new Email("user@example.com"));
        verify(service, org.mockito.Mockito.times(2)).verifyCode(new Email("user@example.com"), "123456");
        verify(service, org.mockito.Mockito.times(2)).revokeProof(PROOF);
    }
    @Test
    void globalVerificationGuardRejectsBeforeReadingTheBodyOrCallingVerification() throws Exception {
        for (Error error : List.of(Error.RATE_LIMITED, Error.SERVICE_UNAVAILABLE)) {
            doThrow(new EmailVerificationException(error, error == Error.RATE_LIMITED ? 30 : 0))
                    .when(service).countVerificationRequest();
            for (String body : List.of("{", "{\"email\":\"user@example.com\",\"code\":\"123456\"}")) {
                org.mockito.Mockito.clearInvocations(service);
                var response = mvc.perform(post("/api/auth/signup/email/verify")
                        .contentType("application/json").content(body)).andReturn().getResponse();
                assertThat(response.getStatus()).isEqualTo(error == Error.RATE_LIMITED ? 429 : 503);
                assertThat(JsonPath.<String>read(response.getContentAsString(), "$.errorCode")).isEqualTo(error.name());
                assertThat(response.getHeader("Retry-After")).isEqualTo(error == Error.RATE_LIMITED ? "30" : null);
                verify(service).countVerificationRequest();
                org.mockito.Mockito.verifyNoMoreInteractions(service);
            }
        }
    }
}
