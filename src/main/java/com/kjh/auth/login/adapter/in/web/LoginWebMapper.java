package com.kjh.auth.login.adapter.in.web;

import com.kjh.auth.common.adapter.in.web.ValidationException;

import com.kjh.auth.common.adapter.in.web.dto.FieldError;
import com.kjh.auth.common.adapter.in.web.dto.LoginResponse;
import com.kjh.auth.login.application.port.in.dto.LoginCommand;
import com.kjh.auth.login.application.port.in.dto.LoginResult;
import com.kjh.auth.account.domain.exception.InvalidLoginIdException;
import com.kjh.auth.account.domain.LoginId;

import java.util.List;
import java.util.Map;

final class LoginWebMapper {
    private LoginWebMapper() {
    }

    static LoginCommand toCommand(Map<String, Object> body) {
        String loginId = requireString(body, "loginId", "아이디를 입력해 주세요.");
        String password = requireString(body, "password", "비밀번호를 입력해 주세요.");
        if (password.codePoints().anyMatch(codePoint ->
                codePoint >= Character.MIN_SURROGATE && codePoint <= Character.MAX_SURROGATE)) {
            throw new ValidationException(List.of(new FieldError("password", "비밀번호에 올바르지 않은 문자가 있습니다.")));
        }
        try {
            return new LoginCommand(new LoginId(loginId), password);
        } catch (InvalidLoginIdException exception) {
            throw new ValidationException(List.of(new FieldError("loginId", "아이디는 영문과 숫자 4~20자로 입력해 주세요.")));
        }
    }

    static LoginResponse toResponse(LoginResult result) {
        return new LoginResponse(result.accessToken(), result.refreshToken(), result.sessionId(),
                result.accessTokenExpiresAt(), result.sessionExpiresAt(), result.replacedPreviousSession());
    }

    private static String requireString(Map<String, Object> body, String field, String message) {
        if (body.get(field) instanceof String value) {
            return value;
        }
        throw new ValidationException(List.of(new FieldError(field, message)));
    }
}
