package com.kjh.auth.signup.adapter.in.web;

import com.kjh.auth.common.adapter.in.web.JsonObjectBodyReader;
import com.kjh.auth.common.adapter.in.web.ValidationException;

import com.kjh.auth.signup.adapter.in.web.docs.NicknameAvailabilityApiDocumentation;

import com.kjh.auth.common.adapter.in.web.dto.FieldError;
import com.kjh.auth.common.adapter.in.web.dto.SuccessResponse;
import com.kjh.auth.signup.application.port.in.NicknameAvailabilityUseCase;
import com.kjh.auth.account.domain.exception.InvalidNicknameException;
import com.kjh.auth.account.domain.Nickname;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.Map;

@RestController
public final class NicknameAvailabilityController {
    private final NicknameAvailabilityUseCase availability;
    private final JsonObjectBodyReader bodyReader;

    public NicknameAvailabilityController(NicknameAvailabilityUseCase availability, ObjectMapper json) {
        this.availability = availability;
        this.bodyReader = new JsonObjectBodyReader(json);
    }

    @NicknameAvailabilityApiDocumentation
    @PostMapping("/api/auth/signup/nickname/check")
    public SuccessResponse check(HttpServletRequest request) {
        Object rawNickname = bodyReader.read(request).get("nickname");
        if (!(rawNickname instanceof String value)) {
            throw new ValidationException(List.of(new FieldError("nickname", "닉네임을 입력해 주세요.")));
        }
        Nickname nickname;
        try {
            nickname = new Nickname(value);
        } catch (InvalidNicknameException exception) {
            throw new ValidationException(List.of(new FieldError("nickname", "닉네임은 완성된 한글, 영문, 숫자 2~10자로 입력해 주세요.")));
        }
        return new SuccessResponse(200, Map.of("available", availability.isAvailable(nickname)));
    }
}
