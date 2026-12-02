package com.kjh.auth.signup.adapter.in.web;

import com.kjh.auth.common.adapter.in.web.JsonObjectBodyReader;

import com.kjh.auth.signup.adapter.in.web.docs.CaregiverSignupApiDocumentation;

import com.kjh.auth.common.adapter.in.web.dto.CaregiverSignupResponse;
import com.kjh.auth.common.adapter.in.web.dto.SuccessResponse;
import com.kjh.auth.signup.application.port.in.CaregiverSignupUseCase;
import com.kjh.auth.signup.application.port.in.dto.CaregiverSignupResult;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.ObjectMapper;

import java.time.Clock;
import java.time.LocalDate;

@RestController
public final class CaregiverSignupController {
    private final CaregiverSignupUseCase signup;
    private final JsonObjectBodyReader bodyReader;
    private final Clock clock;

    public CaregiverSignupController(CaregiverSignupUseCase signup, ObjectMapper json, Clock clock) {
        this.signup = signup;
        bodyReader = new JsonObjectBodyReader(json);
        this.clock = clock;
    }

    @CaregiverSignupApiDocumentation
    @PostMapping("/api/auth/signup/caregiver")
    @ResponseStatus(HttpStatus.CREATED)
    public SuccessResponse signup(HttpServletRequest request) {
        CaregiverSignupResult result = signup.signup(
                new CaregiverSignupWebMapper(bodyReader.read(request)).toCommand(LocalDate.now(clock)));
        return new SuccessResponse(201, new CaregiverSignupResponse(result.uuid(), result.loginId(), result.nickname()));
    }
}
