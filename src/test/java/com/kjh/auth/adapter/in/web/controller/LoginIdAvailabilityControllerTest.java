package com.kjh.auth.adapter.in.web.controller;

import com.kjh.auth.adapter.in.web.AuthRequestArgumentResolver;
import com.kjh.auth.adapter.in.web.exception.GlobalExceptionHandler;
import com.kjh.auth.adapter.in.web.mapper.AvailabilityWebMapper;
import com.kjh.auth.application.exception.LoginIdLookupUnavailableException;
import com.kjh.auth.application.port.in.query.LoginIdAvailabilityUseCase;
import com.kjh.auth.domain.model.LoginId;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.json.JsonMapper;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class LoginIdAvailabilityControllerTest {
    private static final String PATH = "/api/auth/signup/login-id/check";

    private LoginIdAvailabilityUseCase availability;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        availability = mock(LoginIdAvailabilityUseCase.class);
        mvc = MockMvcBuilders.standaloneSetup(new LoginIdAvailabilityController(
                        availability, new AvailabilityWebMapper()))
                .setCustomArgumentResolvers(new AuthRequestArgumentResolver(JsonMapper.builder().build()))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @ParameterizedTest
    @ValueSource(strings = {"A1B2", "A123456789b123456789"})
    void acceptsAsciiLettersAndDigitsAtBothLengthLimits(String loginId) throws Exception {
        LoginId requested = new LoginId(loginId);
        when(availability.isAvailable(requested)).thenReturn(true);

        check("{\"loginId\":\"" + loginId + "\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.available").value(true));
        verify(availability).isAvailable(requested);
    }

    @Test
    void queryParameterCannotSupplyAMissingJsonField() throws Exception {
        mvc.perform(post(PATH).queryParam("loginId", "PetCare")
                        .contentType("application/json").content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details[0].field").value("loginId"));
        verifyNoInteractions(availability);
    }

    @Test
    void returnsAnUnavailableResultAsA200Response() throws Exception {
        when(availability.isAvailable(any())).thenReturn(false);

        check("{\"loginId\":\"PetCare\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.available").value(false));
        verify(availability).isAvailable(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"loginId\":null}", "{\"loginId\":1234}", "{\"loginId\":true}",
            "{\"loginId\":\"abc\"}", "{\"loginId\":\"a123456789b1234567890\"}", "{\"loginId\":\"a_b1\"}",
            "{\"loginId\":\"ＰetCare\"}", "{\"loginId\":\" PetCare\"}", "{\"loginId\":\"PetCare \"}",
            "{\"loginId\":\"Pet Care\"}"})
    void rejectsInvalidLoginIdsWithoutLookingThemUp(String body) throws Exception {
        check(body)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.errorCode").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.details.length()").value(1))
                .andExpect(jsonPath("$.details[0].field").value("loginId"))
                .andExpect(jsonPath("$.details[0].message").isString())
                .andExpect(jsonPath("$.details[0].rejectedValue").doesNotHaveJsonPath());
        verifyNoInteractions(availability);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{", "[]", "null", "{\"loginId\":\"PetCare\"} {}"})
    void rejectsInvalidJsonBodiesWithoutFieldDetails(String body) throws Exception {
        check(body)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.errorCode").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.details").doesNotHaveJsonPath());
        verifyNoInteractions(availability);
    }

    @Test
    void rejectsAnUnsupportedMediaType() throws Exception {
        mvc.perform(post(PATH).contentType(MediaType.TEXT_PLAIN).content("PetCare"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.code").value(415))
                .andExpect(jsonPath("$.errorCode").value("UNSUPPORTED_MEDIA_TYPE"));
        verifyNoInteractions(availability);
    }

    @Test
    void rejectsOversizedRequestBeforeLookingUpLoginId() throws Exception {
        check("{\"loginId\":\"PawKeeper\"}" + " ".repeat(16 * 1024))
                .andExpect(status().is(413))
                .andExpect(jsonPath("$.code").value(413))
                .andExpect(jsonPath("$.errorCode").value("REQUEST_BODY_TOO_LARGE"))
                .andExpect(jsonPath("$.message").value("요청 본문은 16 KiB 이하여야 합니다."))
                .andExpect(jsonPath("$.details").doesNotHaveJsonPath());
        verifyNoInteractions(availability);
    }

    @Test
    void returnsServiceUnavailableWhenDatabaseLookupFails() throws Exception {
        when(availability.isAvailable(any())).thenThrow(new LoginIdLookupUnavailableException());

        check("{\"loginId\":\"PetCare\"}")
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value(503))
                .andExpect(jsonPath("$.errorCode").value("SERVICE_UNAVAILABLE"))
                .andExpect(jsonPath("$.details").doesNotHaveJsonPath())
                .andExpect(jsonPath("$.data").doesNotHaveJsonPath());
    }

    private ResultActions check(String body) throws Exception {
        return mvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON).content(body));
    }
}
