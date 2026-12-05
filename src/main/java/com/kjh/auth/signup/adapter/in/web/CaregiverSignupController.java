package com.kjh.auth.signup.adapter.in.web;

import com.kjh.auth.common.adapter.in.web.JsonObjectBodyReader;

import com.kjh.auth.signup.adapter.in.web.docs.CaregiverSignupApiDocumentation;

import com.kjh.auth.common.adapter.in.web.dto.CaregiverSignupResponse;
import com.kjh.auth.common.adapter.in.web.dto.SuccessResponse;
import com.kjh.auth.signup.application.port.in.CaregiverSignupUseCase;
import com.kjh.auth.signup.application.port.in.dto.CaregiverSignupResult;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.ResponseEntity;
import com.kjh.auth.account.domain.ProfileSetupStatus;
import org.springframework.web.bind.annotation.PostMapping;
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
    public ResponseEntity<SuccessResponse> signup(HttpServletRequest request) {
        CaregiverSignupResult result = signup.signup(
                new CaregiverSignupWebMapper(bodyReader.read(request)).toCommand(LocalDate.now(clock)));
        int status = result.profileSetupStatus() == ProfileSetupStatus.COMPLETED ? 201 : 202;
        return ResponseEntity.status(status).body(new SuccessResponse(status,
                new CaregiverSignupResponse(result.uuid(), result.loginId(), result.nickname())));
    }
}
