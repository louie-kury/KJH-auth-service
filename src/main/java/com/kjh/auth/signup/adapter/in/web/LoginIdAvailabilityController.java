package com.kjh.auth.signup.adapter.in.web;

import com.kjh.auth.common.adapter.in.web.JsonObjectBodyReader;
import com.kjh.auth.common.adapter.in.web.ValidationException;

import com.kjh.auth.signup.adapter.in.web.docs.LoginIdAvailabilityApiDocumentation;

import com.kjh.auth.common.adapter.in.web.dto.FieldError;
import com.kjh.auth.common.adapter.in.web.dto.SuccessResponse;
import com.kjh.auth.signup.application.port.in.LoginIdAvailabilityUseCase;
import com.kjh.auth.account.domain.exception.InvalidLoginIdException;
import com.kjh.auth.account.domain.LoginId;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.Map;

@RestController
public final class LoginIdAvailabilityController {
    private final LoginIdAvailabilityUseCase availability;
    private final JsonObjectBodyReader bodyReader;

    public LoginIdAvailabilityController(LoginIdAvailabilityUseCase availability, ObjectMapper json) {
        this.availability = availability;
        this.bodyReader = new JsonObjectBodyReader(json);
    }

    @LoginIdAvailabilityApiDocumentation
    @PostMapping("/api/auth/signup/login-id/check")
    public SuccessResponse check(HttpServletRequest request) {
        Object rawLoginId = bodyReader.read(request).get("loginId");
        if (!(rawLoginId instanceof String value)) {
            throw new ValidationException(List.of(new FieldError("loginId", "아이디를 입력해 주세요.")));
        }
        LoginId loginId;
        try {
            loginId = new LoginId(value);
        } catch (InvalidLoginIdException exception) {
            throw new ValidationException(List.of(new FieldError("loginId", "아이디는 영문과 숫자 4~20자로 입력해 주세요.")));
        }
        return new SuccessResponse(200, Map.of("available", availability.isAvailable(loginId)));
    }
}
