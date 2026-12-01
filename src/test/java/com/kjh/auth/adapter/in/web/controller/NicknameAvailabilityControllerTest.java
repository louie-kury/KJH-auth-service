package com.kjh.auth.adapter.in.web.controller;

import com.kjh.auth.adapter.in.web.AuthRequestArgumentResolver;
import com.kjh.auth.adapter.in.web.exception.GlobalExceptionHandler;
import com.kjh.auth.adapter.in.web.mapper.AvailabilityWebMapper;
import com.kjh.auth.application.exception.NicknameLookupUnavailableException;
import com.kjh.auth.application.port.in.query.NicknameAvailabilityUseCase;
import com.kjh.auth.domain.model.Nickname;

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

class NicknameAvailabilityControllerTest {
    private static final String PATH = "/api/auth/signup/nickname/check";

    private NicknameAvailabilityUseCase availability;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        availability = mock(NicknameAvailabilityUseCase.class);
        mvc = MockMvcBuilders.standaloneSetup(new NicknameAvailabilityController(
                        availability, new AvailabilityWebMapper()))
                .setCustomArgumentResolvers(new AuthRequestArgumentResolver(JsonMapper.builder().build()))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @ParameterizedTest
    @ValueSource(strings = {"가힣", "가나다라AbC123"})
    void acceptsHangulAsciiLettersAndDigitsAtBothLengthLimits(String nickname) throws Exception {
        Nickname requested = new Nickname(nickname);
        when(availability.isAvailable(requested)).thenReturn(true);

        check("{\"nickname\":\"" + nickname + "\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.available").value(true));
        verify(availability).isAvailable(requested);
    }

    @Test
    void returnsAnUnavailableResultAsA200Response() throws Exception {
        when(availability.isAvailable(any())).thenReturn(false);

        check("{\"nickname\":\"MoMo\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.available").value(false));
        verify(availability).isAvailable(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"nickname\":null}", "{\"nickname\":1234}", "{\"nickname\":true}",
            "{\"nickname\":\"가\"}", "{\"nickname\":\"가나다라마바사아자차카\"}", "{\"nickname\":\"가_나\"}",
            "{\"nickname\":\"Ｍomo\"}", "{\"nickname\":\"ㄱㅏ\"}", "{\"nickname\":\"가나\"}",
            "{\"nickname\":\"🐶모모\"}", "{\"nickname\":\" MoMo\"}", "{\"nickname\":\"MoMo \"}",
            "{\"nickname\":\"Mo Mo\"}"})
    void rejectsInvalidNicknamesWithoutLookingThemUp(String body) throws Exception {
        check(body)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.errorCode").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.details.length()").value(1))
                .andExpect(jsonPath("$.details[0].field").value("nickname"))
                .andExpect(jsonPath("$.details[0].message").isString())
                .andExpect(jsonPath("$.details[0].rejectedValue").doesNotHaveJsonPath());
        verifyNoInteractions(availability);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{", "[]", "null", "{\"nickname\":\"MoMo\"} {}"})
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
        mvc.perform(post(PATH).contentType(MediaType.TEXT_PLAIN).content("MoMo"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.code").value(415))
                .andExpect(jsonPath("$.errorCode").value("UNSUPPORTED_MEDIA_TYPE"));
        verifyNoInteractions(availability);
    }

    @Test
    void returnsServiceUnavailableWhenDatabaseLookupFails() throws Exception {
        when(availability.isAvailable(any())).thenThrow(new NicknameLookupUnavailableException());

        check("{\"nickname\":\"MoMo\"}")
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
