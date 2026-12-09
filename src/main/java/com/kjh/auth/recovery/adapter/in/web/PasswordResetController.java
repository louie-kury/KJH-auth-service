package com.kjh.auth.recovery.adapter.in.web;

import com.kjh.auth.account.domain.Email;
import com.kjh.auth.account.domain.LoginId;
import com.kjh.auth.common.adapter.in.web.JsonObjectBodyReader;
import com.kjh.auth.common.adapter.in.web.ValidationException;
import com.kjh.auth.common.adapter.in.web.dto.ErrorResponse;
import com.kjh.auth.common.adapter.in.web.dto.FieldError;
import com.kjh.auth.common.adapter.in.web.dto.SuccessResponse;
import com.kjh.auth.recovery.adapter.in.web.docs.PasswordResetCodeApiDocumentation;
import com.kjh.auth.recovery.adapter.in.web.docs.PasswordResetVerifyApiDocumentation;
import com.kjh.auth.recovery.application.exception.LoginIdRecoveryException;
import com.kjh.auth.recovery.application.exception.PasswordResetException;
import com.kjh.auth.recovery.application.port.in.PasswordResetUseCase;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Map;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.ObjectMapper;

@RestController
public final class PasswordResetController {
    private final PasswordResetUseCase reset;
    private final JsonObjectBodyReader bodyReader;

    public PasswordResetController(PasswordResetUseCase reset, ObjectMapper json) {
        this.reset = reset;
        bodyReader = new JsonObjectBodyReader(json);
    }

    @PasswordResetCodeApiDocumentation
    @PostMapping("/api/auth/password-reset/code")
    public ResponseEntity<SuccessResponse> sendCode(HttpServletRequest request) {
        reset.countSendRequest();
        Map<String, Object> body = bodyReader.read(request);
        reset.sendCode(loginId(body), email(body));
        return ResponseEntity.accepted().cacheControl(CacheControl.noStore()).body(new SuccessResponse(202,
                Map.of("message", "아이디와 이메일이 일치하는 계정이 있으면 인증번호를 보내드립니다.")));
    }

    @PasswordResetVerifyApiDocumentation
    @PostMapping("/api/auth/password-reset/verify")
    public ResponseEntity<SuccessResponse> verifyCode(HttpServletRequest request) {
        reset.countVerificationRequest();
        Map<String, Object> body = bodyReader.read(request);
        if (!(body.get("code") instanceof String code) || !code.matches("[0-9]{6}")) {
            throw invalid("code", "인증번호는 숫자 6자리로 입력해 주세요.");
        }
        String token = reset.verifyCode(loginId(body), email(body), code);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new SuccessResponse(200, Map.of("resetToken", token)));
    }

    private static LoginId loginId(Map<String, Object> body) {
        if (body.get("loginId") instanceof String value) {
            try {
                return new LoginId(value);
            } catch (IllegalArgumentException exception) {
                throw invalid("loginId", "아이디는 영문과 숫자 4~20자로 입력해 주세요.");
            }
        }
        throw invalid("loginId", "아이디를 입력해 주세요.");
    }

    private static Email email(Map<String, Object> body) {
        if (body.get("email") instanceof String value) {
            try {
                return new Email(value);
            } catch (IllegalArgumentException exception) {
                throw invalid("email", "이메일 형식을 확인해 주세요.");
            }
        }
        throw invalid("email", "가입 이메일을 입력해 주세요.");
    }

    private static ValidationException invalid(String field, String message) {
        return new ValidationException(List.of(new FieldError(field, message)));
    }

    @ExceptionHandler(LoginIdRecoveryException.class)
    public ResponseEntity<ErrorResponse> limitError(LoginIdRecoveryException exception) {
        boolean limited = exception.error() == LoginIdRecoveryException.Error.RATE_LIMITED;
        var response = ResponseEntity.status(limited ? 429 : 503).cacheControl(CacheControl.noStore());
        if (limited) {
            response.header(HttpHeaders.RETRY_AFTER, Long.toString(exception.retryAfterSeconds()));
        }
        return response.body(new ErrorResponse(limited ? 429 : 503, exception.error().name(),
                limited ? "요청이 너무 많습니다. 잠시 후 다시 시도해 주세요." : "인증 서비스를 사용할 수 없습니다. 잠시 후 다시 시도해 주세요.", null));
    }

    @ExceptionHandler(PasswordResetException.class)
    public ResponseEntity<ErrorResponse> resetError(PasswordResetException exception) {
        boolean invalid = exception.error() == PasswordResetException.Error.INVALID_RESET_CODE;
        int status = invalid ? 400 : 503;
        String message = invalid ? "인증번호를 확인할 수 없습니다. 인증번호를 확인하거나 다시 요청해 주세요."
                : "인증 서비스를 사용할 수 없습니다. 잠시 후 다시 시도해 주세요.";
        return ResponseEntity.status(status).cacheControl(CacheControl.noStore())
                .body(new ErrorResponse(status, exception.error().name(), message, null));
    }
}
