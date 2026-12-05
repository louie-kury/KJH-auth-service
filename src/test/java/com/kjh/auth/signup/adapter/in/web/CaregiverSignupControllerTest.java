package com.kjh.auth.signup.adapter.in.web;

import com.kjh.auth.common.adapter.in.web.GlobalExceptionHandler;

import com.kjh.auth.signup.application.exception.CaregiverSignupException;
import com.kjh.auth.signup.application.port.in.CaregiverSignupUseCase;
import com.kjh.auth.signup.application.port.in.dto.CaregiverSignupCommand;
import com.kjh.auth.signup.application.port.in.dto.CaregiverSignupResult;
import com.kjh.auth.signup.domain.exception.InvalidBirthDateException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.json.JsonMapper;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class CaregiverSignupControllerTest {
    private static final String PATH = "/api/auth/signup/caregiver";
    private static final String PROOF = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA";
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-11-29T15:30:00Z"), ZoneId.of("Asia/Seoul"));
    private static final LocalDate TODAY_IN_SEOUL = LocalDate.of(2026, 11, 30);
    private static final String ACCOUNT_UUID = "b38578e2-ec43-48e0-bfae-d9c7baab1f32";
    private static final CaregiverSignupResult SIGNUP_RESULT = new CaregiverSignupResult(ACCOUNT_UUID,
            "PawKeeper", "모모A");

    private final JsonMapper json = JsonMapper.builder().build();
    private final CaregiverSignupUseCase signup = mock(CaregiverSignupUseCase.class);
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(new CaregiverSignupController(signup, json, CLOCK))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void pendingSignupReturns202AndResumeMayOmitTheConsumedEmailProof() throws Exception {
        Map<String, Object> body = validBody();
        body.remove("emailVerificationProof");
        when(signup.signup(any())).thenReturn(new CaregiverSignupResult(ACCOUNT_UUID, "PawKeeper", "모모A",
                com.kjh.auth.account.domain.ProfileSetupStatus.PENDING));
        submit(body).andExpect(status().isAccepted()).andExpect(jsonPath("$.code").value(202));
        var captured = ArgumentCaptor.forClass(CaregiverSignupCommand.class);
        verify(signup).signup(captured.capture());
        assertThat(captured.getValue().emailVerificationProof()).isNull();
    }

    @Test
    void mapsValidInputsIncludingSeoulTodayAndReturnsTheCreatedAccount() throws Exception {
        Map<String, Object> body = validBody();
        body.put("name", " \u00a0\u0085홍길동\u0085\u00a0 ");
        body.put("password", "Paws e\u0301 걷기 🐶 Longer");
        body.put("birthDate", TODAY_IN_SEOUL.toString());

        when(signup.signup(any())).thenReturn(SIGNUP_RESULT);

        submit(body).andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value(201))
                .andExpect(jsonPath("$.data.length()").value(3))
                .andExpect(jsonPath("$.data.uuid").value(ACCOUNT_UUID))
                .andExpect(jsonPath("$.data.loginId").value("PawKeeper"))
                .andExpect(jsonPath("$.data.nickname").value("모모A"));

        var command = ArgumentCaptor.forClass(CaregiverSignupCommand.class);
        verify(signup).signup(command.capture());
        assertThat(command.getValue().loginId().value()).isEqualTo("PawKeeper");
        assertThat(command.getValue().nickname().value()).isEqualTo("모모A");
        assertThat(command.getValue().name()).isEqualTo("홍길동");
        assertThat(command.getValue().password()).isEqualTo("Paws é 걷기 🐶 Longer");
        assertThat(command.getValue().birthDate()).isEqualTo(TODAY_IN_SEOUL);
        assertThat(command.getValue().emailVerificationProof()).isEqualTo(PROOF);
    }

    @Test
    void rejectsFutureBirthDateWithTheExistingFieldError() throws Exception {
        Map<String, Object> body = validBody();
        body.put("birthDate", TODAY_IN_SEOUL.plusDays(1).toString());

        assertBirthDateError(submit(body));
        verifyNoInteractions(signup);
    }

    @ParameterizedTest
    @MethodSource("invalidFields")
    void rejectsInvalidFieldsBeforeSignup(String field, Object value) throws Exception {
        Map<String, Object> body = validBody();
        body.put(field, value);

        submit(body).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.errorCode").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.details.length()").value(1))
                .andExpect(jsonPath("$.details[0].field").value(field))
                .andExpect(jsonPath("$.details[0].rejectedValue").doesNotHaveJsonPath());
        verifyNoInteractions(signup);
    }

    static Stream<Arguments> invalidFields() {
        return Stream.of(
                Arguments.of("loginId", " PawKeeper"),
                Arguments.of("nickname", "모 모"),
                Arguments.of("name", "  김  "),
                Arguments.of("name", "홍 길동"),
                Arguments.of("name", "홍\u00a0길동"),
                Arguments.of("name", "홍\u0085길동"),
                Arguments.of("name", "가".repeat(51)),
                Arguments.of("phoneNumber", "01912345678"),
                Arguments.of("phoneNumber", "0101234567"),
                Arguments.of("phoneNumber", "010-1234-5678"),
                Arguments.of("gender", "male"),
                Arguments.of("birthDate", "2025-02-29"),
                Arguments.of("birthDate", "2000-2-29"),
                Arguments.of("email", "invalid-email"),
                Arguments.of("address", "   "),
                Arguments.of("address", "가".repeat(256)),
                Arguments.of("termsAgreed", false),
                Arguments.of("termsAgreed", "true"),
                Arguments.of("emailVerificationProof", 123),
                Arguments.of("password", "🐶".repeat(14)),
                Arguments.of("password", "🐶".repeat(65)),
                Arguments.of("password", " ".repeat(15)),
                Arguments.of("password", "Long password \n value"),
                Arguments.of("password", "Another\u0000LongPassword"));
    }

    @ParameterizedTest
    @ValueSource(ints = {15, 64})
    void acceptsPasswordLimitsInUnicodeCodePoints(int size) throws Exception {
        Map<String, Object> body = validBody();
        body.put("password", "K9" + "🐶".repeat(size - 2));
        when(signup.signup(any())).thenReturn(SIGNUP_RESULT);

        submit(body).andExpect(status().isCreated());
        verify(signup).signup(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"iWALKdOGSnUMBER9", "ıWALKdOGSnUMBER9"})
    void rejectsPasswordMatchingLoginIdWithoutConsiderationOfCase(String password) throws Exception {
        Map<String, Object> body = validBody();
        body.put("loginId", "IwalkDogsNumber9");
        body.put("password", password);

        submit(body).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.details[0].field").value("password"))
                .andExpect(jsonPath("$.details[0].message").value("비밀번호는 아이디와 달라야 합니다."));
        verifyNoInteractions(signup);
    }

    @Test
    void rejectsAnUnpairedSurrogateInThePassword() throws Exception {
        Map<String, Object> body = validBody();
        body.put("password", "PasswordSentinel");
        String rawJson = json.writeValueAsString(body).replace("PasswordSentinel", "Long password \\uD800");

        mvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON).content(rawJson))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.details[0].field").value("password"));
        verifyNoInteractions(signup);
    }

    @Test
    void rejectsMalformedJsonWithoutFieldDetails() throws Exception {
        mvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON).content("{"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.details").doesNotHaveJsonPath());
        verifyNoInteractions(signup);
    }

    @Test
    void rejectsNonJsonBodies() throws Exception {
        mvc.perform(post(PATH).contentType(MediaType.TEXT_PLAIN).content("plain"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.errorCode").value("UNSUPPORTED_MEDIA_TYPE"));
        verifyNoInteractions(signup);
    }

    @Test
    void mapsBirthDateRejectionFromTheUseCaseToTheSameFieldError() throws Exception {
        when(signup.signup(any())).thenThrow(new InvalidBirthDateException());

        assertBirthDateError(submit(validBody()));
    }

    @ParameterizedTest
    @MethodSource("signupFailures")
    void mapsSignupFailuresToTheirPublicErrors(CaregiverSignupException.Error error, int httpStatus) throws Exception {
        when(signup.signup(any())).thenThrow(new CaregiverSignupException(error));

        submit(validBody()).andExpect(status().is(httpStatus))
                .andExpect(jsonPath("$.code").value(httpStatus))
                .andExpect(jsonPath("$.errorCode").value(error.name()))
                .andExpect(jsonPath("$.details").doesNotHaveJsonPath());
    }

    static Stream<Arguments> signupFailures() {
        return Stream.of(
                Arguments.of(CaregiverSignupException.Error.EMAIL_VERIFICATION_PROOF_INVALID, 400),
                Arguments.of(CaregiverSignupException.Error.EMAIL_VERIFICATION_EMAIL_MISMATCH, 400),
                Arguments.of(CaregiverSignupException.Error.LOGIN_ID_ALREADY_EXISTS, 409),
                Arguments.of(CaregiverSignupException.Error.NICKNAME_ALREADY_EXISTS, 409),
                Arguments.of(CaregiverSignupException.Error.EMAIL_ALREADY_EXISTS, 409),
                Arguments.of(CaregiverSignupException.Error.SERVICE_UNAVAILABLE, 503));
    }

    private static void assertBirthDateError(ResultActions response) throws Exception {
        response.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.errorCode").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.details.length()").value(1))
                .andExpect(jsonPath("$.details[0].field").value("birthDate"))
                .andExpect(jsonPath("$.details[0].message").value("생일은 YYYY-MM-DD 형식의 유효한 날짜로 입력해 주세요."))
                .andExpect(jsonPath("$.details[0].rejectedValue").doesNotHaveJsonPath());
    }

    private ResultActions submit(Map<String, Object> body) throws Exception {
        return mvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(body)));
    }

    private static Map<String, Object> validBody() {
        Map<String, Object> body = new LinkedHashMap<>(Map.of(
                "loginId", "PawKeeper",
                "name", "홍길동",
                "nickname", "모모A",
                "password", "Paws Lead 324 Walks",
                "phoneNumber", "01012345678",
                "gender", "FEMALE",
                "birthDate", "2000-02-29",
                "address", "서울시 테스트길 10",
                "termsAgreed", true,
                "email", "Keeper@example.test"));
        body.put("emailVerificationProof", PROOF);
        return body;
    }
}
