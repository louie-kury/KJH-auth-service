package com.kjh.auth.adapter.in.web.mapper;

import com.kjh.auth.adapter.in.web.exception.EmailVerificationErrorCode;
import com.kjh.auth.adapter.in.web.exception.ValidationException;
import com.kjh.auth.adapter.in.web.vo.CaregiverSignupRequestVo;
import com.kjh.auth.adapter.in.web.vo.CaregiverSignupResponseVo;
import com.kjh.auth.adapter.in.web.vo.FieldErrorResponseVo;
import com.kjh.auth.application.port.in.dto.CaregiverSignupCommand;
import com.kjh.auth.application.port.in.dto.CaregiverSignupResult;
import com.kjh.auth.domain.model.CaregiverSignupFields;
import com.kjh.auth.domain.model.Email;
import com.kjh.auth.domain.model.Gender;
import com.kjh.auth.domain.model.LoginId;
import com.kjh.auth.domain.model.Nickname;

import org.springframework.stereotype.Component;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.regex.Pattern;

@Component
public final class CaregiverSignupWebMapper {
    public CaregiverSignupCommand toCommand(CaregiverSignupRequestVo request, LocalDate today) {
        return new Fields(request).toCommand(today);
    }

    public CaregiverSignupResponseVo toResponse(CaregiverSignupResult result) {
        return new CaregiverSignupResponseVo(result.uuid(), result.loginId(), result.nickname());
    }

    private static final class Fields {
        private static final Pattern DATE = Pattern.compile("[0-9]{4}-[0-9]{2}-[0-9]{2}");
        private final CaregiverSignupRequestVo body;
        private final List<FieldErrorResponseVo> errors = new ArrayList<>();

        private Fields(CaregiverSignupRequestVo body) {
            this.body = body;
        }

        private CaregiverSignupCommand toCommand(LocalDate today) {
            LoginId loginId = parse(body.loginId(), "loginId", LoginId::new, "아이디는 영문과 숫자 4~20자로 입력해 주세요.");
            String name = parse(body.name(), "name", CaregiverSignupFields::name, "이름은 공백 없이 2~50자로 입력해 주세요.");
            Nickname nickname = parse(body.nickname(), "nickname", Nickname::new, "닉네임은 완성된 한글, 영문, 숫자 2~10자로 입력해 주세요.");
            String password = parsePassword(loginId);
            String phoneNumber = parse(body.phoneNumber(), "phoneNumber", CaregiverSignupFields::phoneNumber,
                    "전화번호는 010으로 시작하는 숫자 11자리로 입력해 주세요.");
            Gender gender = parse(body.gender(), "gender", Gender::valueOf, "성별은 MALE, FEMALE, UNKNOWN 중 하나여야 합니다.");
            LocalDate birthDate = parse(body.birthDate(), "birthDate", value -> parseBirthDate(value, today),
                    "생일은 YYYY-MM-DD 형식의 유효한 날짜로 입력해 주세요.");
            String address = parse(body.address(), "address", CaregiverSignupFields::address, "주소는 공백만으로 구성할 수 없으며 최대 255자입니다.");
            if (!body.termsAgreed()) {
                errors.add(new FieldErrorResponseVo("termsAgreed", "약관에 동의해 주세요."));
            }
            Email email = parse(body.email(), "email", Email::new, EmailVerificationErrorCode.EMAIL_FORMAT_MESSAGE);
            String proof = string(body.emailVerificationProof(), "emailVerificationProof");
            if (!errors.isEmpty()) {
                throw new ValidationException(List.copyOf(errors));
            }
            return new CaregiverSignupCommand(loginId, name, nickname, password, phoneNumber, gender, birthDate,
                    address, email, proof);
        }

        private String parsePassword(LoginId loginId) {
            String submitted = string(body.password(), "password");
            if (submitted == null) {
                return null;
            }
            String normalized = CaregiverSignupFields.normalizePassword(submitted);
            if (CaregiverSignupFields.passwordMatchesLoginId(normalized, loginId)) {
                errors.add(new FieldErrorResponseVo("password", "비밀번호는 아이디와 달라야 합니다."));
                return null;
            }
            try {
                return CaregiverSignupFields.validatePassword(normalized);
            } catch (IllegalArgumentException exception) {
                errors.add(new FieldErrorResponseVo("password", "비밀번호는 제어 문자 없이 15~64자로 입력해 주세요. 공백만 입력할 수 없습니다."));
                return null;
            }
        }

        private static LocalDate parseBirthDate(String value, LocalDate today) {
            if (!DATE.matcher(value).matches()) {
                throw new IllegalArgumentException("Invalid birth date format");
            }
            LocalDate date = CaregiverSignupFields.birthDate(LocalDate.parse(value));
            if (date.isAfter(today)) {
                throw new IllegalArgumentException("Birth date is in the future");
            }
            return date;
        }

        private <T> T parse(String input, String field, Function<String, T> parser, String message) {
            String value = string(input, field);
            if (value == null) {
                return null;
            }
            try {
                return parser.apply(value);
            } catch (IllegalArgumentException | DateTimeException exception) {
                errors.add(new FieldErrorResponseVo(field, message));
                return null;
            }
        }

        private String string(String value, String field) {
            if (value != null) {
                return value;
            }
            errors.add(new FieldErrorResponseVo(field, "필수 항목을 문자열로 입력해 주세요."));
            return null;
        }
    }
}
