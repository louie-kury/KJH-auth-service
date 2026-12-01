package com.kjh.auth.adapter.in.web.mapper;

import com.kjh.auth.adapter.in.web.exception.ValidationException;
import com.kjh.auth.adapter.in.web.vo.FieldErrorResponseVo;
import com.kjh.auth.adapter.in.web.vo.LoginIdCheckRequestVo;
import com.kjh.auth.adapter.in.web.vo.NicknameCheckRequestVo;
import com.kjh.auth.domain.exception.InvalidLoginIdException;
import com.kjh.auth.domain.exception.InvalidNicknameException;
import com.kjh.auth.domain.model.LoginId;
import com.kjh.auth.domain.model.Nickname;

import org.springframework.stereotype.Component;

import java.util.List;

@Component
public final class AvailabilityWebMapper {
    public LoginId toLoginId(LoginIdCheckRequestVo request) {
        String value = request.loginId();
        if (value == null) {
            throw new ValidationException(List.of(new FieldErrorResponseVo("loginId", "아이디를 문자열로 입력해 주세요.")));
        }
        try {
            return new LoginId(value);
        } catch (InvalidLoginIdException exception) {
            throw new ValidationException(List.of(new FieldErrorResponseVo("loginId", "아이디는 영문과 숫자 4~20자로 입력해 주세요.")));
        }
    }

    public Nickname toNickname(NicknameCheckRequestVo request) {
        String value = request.nickname();
        if (value == null) {
            throw new ValidationException(List.of(new FieldErrorResponseVo("nickname", "닉네임을 문자열로 입력해 주세요.")));
        }
        try {
            return new Nickname(value);
        } catch (InvalidNicknameException exception) {
            throw new ValidationException(List.of(new FieldErrorResponseVo("nickname", "닉네임은 완성된 한글, 영문, 숫자 2~10자로 입력해 주세요.")));
        }
    }
}
