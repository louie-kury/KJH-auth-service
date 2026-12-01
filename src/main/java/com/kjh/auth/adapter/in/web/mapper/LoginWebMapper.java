package com.kjh.auth.adapter.in.web.mapper;

import com.kjh.auth.adapter.in.web.exception.ValidationException;
import com.kjh.auth.adapter.in.web.vo.FieldErrorResponseVo;
import com.kjh.auth.adapter.in.web.vo.LoginRequestVo;
import com.kjh.auth.adapter.in.web.vo.LoginResponseVo;
import com.kjh.auth.application.port.in.dto.LoginCommand;
import com.kjh.auth.application.port.in.dto.LoginResult;
import com.kjh.auth.domain.exception.InvalidLoginIdException;
import com.kjh.auth.domain.model.LoginId;

import org.springframework.stereotype.Component;

import java.util.List;

@Component
public final class LoginWebMapper {

    public LoginCommand toCommand(LoginRequestVo request) {
        String loginId = requireString(request.loginId(), "loginId", "아이디를 문자열로 입력해 주세요.");
        String password = requireString(request.password(), "password", "비밀번호를 문자열로 입력해 주세요.");
        if (password.codePoints().anyMatch(codePoint ->
                codePoint >= Character.MIN_SURROGATE && codePoint <= Character.MAX_SURROGATE)) {
            throw new ValidationException(List.of(new FieldErrorResponseVo("password", "비밀번호에 올바르지 않은 문자가 있습니다.")));
        }
        try {
            return new LoginCommand(new LoginId(loginId), password);
        } catch (InvalidLoginIdException exception) {
            throw new ValidationException(List.of(new FieldErrorResponseVo("loginId", "아이디는 영문과 숫자 4~20자로 입력해 주세요.")));
        }
    }

    public LoginResponseVo toResponse(LoginResult result) {
        return new LoginResponseVo(result.accessToken(), result.refreshToken());
    }

    private static String requireString(String value, String field, String message) {
        if (value != null) {
            return value;
        }
        throw new ValidationException(List.of(new FieldErrorResponseVo(field, message)));
    }
}
