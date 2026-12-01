package com.kjh.auth.adapter.in.web.mapper;

import com.kjh.auth.adapter.in.web.exception.EmailVerificationErrorCode;
import com.kjh.auth.adapter.in.web.exception.ValidationException;
import com.kjh.auth.adapter.in.web.vo.EmailCodeRequestVo;
import com.kjh.auth.adapter.in.web.vo.EmailProofRevocationRequestVo;
import com.kjh.auth.adapter.in.web.vo.EmailVerificationRequestVo;
import com.kjh.auth.adapter.in.web.vo.FieldErrorResponseVo;
import com.kjh.auth.domain.model.Email;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

@Component
public final class SignupEmailWebMapper {
    private static final Pattern CODE = Pattern.compile("[0-9]{6}");

    public Email toEmail(EmailCodeRequestVo request) {
        return validate(request.email(), null, false);
    }

    public Email toEmail(EmailVerificationRequestVo request) {
        return validate(request.email(), request.code(), true);
    }

    public String toProof(EmailProofRevocationRequestVo request) {
        if (request.emailVerificationProof() == null) {
            throw new ValidationException(List.of(new FieldErrorResponseVo("emailVerificationProof", "필수 항목을 문자열로 입력해 주세요.")));
        }
        return request.emailVerificationProof();
    }

    private static Email validate(String rawEmail, String code, boolean requiresCode) {
        List<FieldErrorResponseVo> errors = new ArrayList<>();
        Email email = null;
        if (rawEmail == null) {
            errors.add(new FieldErrorResponseVo("email", EmailVerificationErrorCode.EMAIL_TYPE_MESSAGE));
        } else {
            try {
                email = new Email(rawEmail);
            } catch (IllegalArgumentException exception) {
                errors.add(new FieldErrorResponseVo("email", EmailVerificationErrorCode.EMAIL_FORMAT_MESSAGE));
            }
        }
        if (requiresCode && (code == null || !CODE.matcher(code).matches())) {
            errors.add(new FieldErrorResponseVo("code", EmailVerificationErrorCode.CODE_FORMAT_MESSAGE));
        }
        if (!errors.isEmpty()) {
            throw new ValidationException(List.copyOf(errors));
        }
        return email;
    }
}
