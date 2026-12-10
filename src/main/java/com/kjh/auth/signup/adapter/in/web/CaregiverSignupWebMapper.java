package com.kjh.auth.signup.adapter.in.web;

import com.kjh.auth.account.domain.PasswordNormalization;
import com.kjh.auth.common.adapter.in.web.ValidationException;
import com.kjh.auth.common.adapter.in.web.EmailVerificationErrorCode;

import com.kjh.auth.common.adapter.in.web.dto.FieldError;
import com.kjh.auth.signup.application.port.in.dto.CaregiverSignupCommand;
import com.kjh.auth.signup.domain.CaregiverSignupFields;
import com.kjh.auth.account.domain.Email;
import com.kjh.auth.account.domain.Gender;
import com.kjh.auth.account.domain.LoginId;
import com.kjh.auth.account.domain.Nickname;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.regex.Pattern;

final class CaregiverSignupWebMapper {
    private static final Pattern DATE = Pattern.compile("[0-9]{4}-[0-9]{2}-[0-9]{2}");
    private final Map<String, Object> body;
    private final List<FieldError> errors = new ArrayList<>();

    CaregiverSignupWebMapper(Map<String, Object> body) {
        this.body = body;
    }

    CaregiverSignupCommand toCommand(LocalDate today) {
        LoginId loginId = parse("loginId", LoginId::new, "아이디는 영문과 숫자 4~20자로 입력해 주세요.");
        String name = parse("name", CaregiverSignupFields::name, "이름은 공백 없이 2~50자로 입력해 주세요.");
        Nickname nickname = parse("nickname", Nickname::new, "닉네임은 완성된 한글, 영문, 숫자 2~10자로 입력해 주세요.");
        String password = parsePassword(loginId);
        String phoneNumber = parse("phoneNumber", CaregiverSignupFields::phoneNumber,
                "전화번호는 010으로 시작하는 숫자 11자리로 입력해 주세요.");
        Gender gender = parse("gender", Gender::valueOf, "성별을 확인해 주세요.");
        LocalDate birthDate = parse("birthDate", value -> parseBirthDate(value, today), EmailVerificationErrorCode.BIRTH_DATE_MESSAGE);
        String address = parse("address", CaregiverSignupFields::address, "주소는 공백만으로 구성할 수 없으며 최대 255자입니다.");
        if (!Boolean.TRUE.equals(body.get("termsAgreed"))) {
            errors.add(new FieldError("termsAgreed", "약관에 동의해 주세요."));
        }
        Email email = parse("email", Email::new, EmailVerificationErrorCode.EMAIL_FORMAT_MESSAGE);
        Object submittedProof = body.get("emailVerificationProof");
        String proof = submittedProof instanceof String value ? value : null;
        if (submittedProof != null && !(submittedProof instanceof String)) {
            errors.add(new FieldError("emailVerificationProof", "이메일 인증 증명값을 확인해 주세요."));
        }
        if (!errors.isEmpty()) {
            throw new ValidationException(List.copyOf(errors));
        }
        return new CaregiverSignupCommand(loginId, name, nickname, password, phoneNumber, gender, birthDate,
                address, email, proof);
    }

    private String parsePassword(LoginId loginId) {
        String submitted = string("password");
        if (submitted == null) {
            return null;
        }
        String normalized = PasswordNormalization.normalize(submitted);
        if (CaregiverSignupFields.passwordMatchesLoginId(normalized, loginId)) {
            errors.add(new FieldError("password", "비밀번호는 아이디와 달라야 합니다."));
            return null;
        }
        try {
            return CaregiverSignupFields.validatePassword(normalized);
        } catch (IllegalArgumentException exception) {
            errors.add(new FieldError("password", "비밀번호는 제어 문자 없이 15~64자로 입력해 주세요. 공백만 입력할 수 없습니다."));
            return null;
        }
    }

    private static LocalDate parseBirthDate(String value, LocalDate today) {
        if (!DATE.matcher(value).matches()) {
            throw new IllegalArgumentException("Invalid birth date format");
        }
        return CaregiverSignupFields.birthDate(LocalDate.parse(value), today);
    }

    private <T> T parse(String field, Function<String, T> parser, String message) {
        String value = string(field);
        if (value == null) {
            return null;
        }
        try {
            return parser.apply(value);
        } catch (IllegalArgumentException | DateTimeException exception) {
            errors.add(new FieldError(field, message));
            return null;
        }
    }

    private String string(String field) {
        if (body.get(field) instanceof String value) {
            return value;
        }
        errors.add(new FieldError(field, "필수 항목을 입력해 주세요."));
        return null;
    }
}
