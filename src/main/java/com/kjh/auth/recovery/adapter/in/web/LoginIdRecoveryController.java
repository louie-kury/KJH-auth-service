package com.kjh.auth.recovery.adapter.in.web;

import com.kjh.auth.account.domain.Email;
import com.kjh.auth.common.adapter.in.web.JsonObjectBodyReader;
import com.kjh.auth.common.adapter.in.web.ValidationException;
import com.kjh.auth.common.adapter.in.web.dto.ErrorResponse;
import com.kjh.auth.common.adapter.in.web.dto.FieldError;
import com.kjh.auth.common.adapter.in.web.dto.SuccessResponse;
import com.kjh.auth.recovery.application.exception.LoginIdRecoveryException;
import com.kjh.auth.recovery.application.port.in.LoginIdRecoveryUseCase;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.ObjectMapper;

@RestController
public final class LoginIdRecoveryController {
    private static final Logger LOGGER = LoggerFactory.getLogger(LoginIdRecoveryController.class);
    private final LoginIdRecoveryUseCase recovery;
    private final JsonObjectBodyReader bodyReader;

    public LoginIdRecoveryController(LoginIdRecoveryUseCase recovery, ObjectMapper json) {
        this.recovery = recovery;
        this.bodyReader = new JsonObjectBodyReader(json);
    }

    @LoginIdRecoveryApiDocumentation
    @PostMapping("/api/auth/find-login-id")
    public ResponseEntity<SuccessResponse> recover(HttpServletRequest request) {
        recovery.countRequest();
        Object rawEmail = bodyReader.read(request).get("email");
        Email email;
        if (!(rawEmail instanceof String text)) {
            throw invalidEmail();
        }
        try {
            email = new Email(text);
        } catch (IllegalArgumentException exception) {
            throw invalidEmail();
        }
        recovery.recover(email);
        return ResponseEntity.accepted().cacheControl(CacheControl.noStore()).body(new SuccessResponse(202,
                Map.of("message", "입력한 이메일로 가입된 계정이 있으면 아이디를 보내드립니다.")));
    }

    @ExceptionHandler(LoginIdRecoveryException.class)
    public ResponseEntity<ErrorResponse> recoveryError(LoginIdRecoveryException exception) {
        boolean limited = exception.error() == LoginIdRecoveryException.Error.RATE_LIMITED;
        int status = limited ? 429 : 503;
        var response = ResponseEntity.status(status).cacheControl(CacheControl.noStore());
        if (limited) {
            response.header(HttpHeaders.RETRY_AFTER, Long.toString(exception.retryAfterSeconds()));
        } else {
            LOGGER.warn("Login ID recovery request processing unavailable");
        }
        return response.body(new ErrorResponse(status, exception.error().name(), limited
                ? "요청이 너무 많습니다. 잠시 후 다시 시도해 주세요."
                : "일시적으로 요청을 처리할 수 없습니다. 잠시 후 다시 시도해 주세요.", null));
    }

    private static ValidationException invalidEmail() {
        return new ValidationException(List.of(new FieldError("email", "올바른 이메일 주소를 입력해 주세요.")));
    }
}
