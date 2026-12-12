package com.kjh.auth.withdrawal.adapter.in.web;

import com.kjh.auth.common.adapter.in.web.JsonObjectBodyReader;
import com.kjh.auth.common.adapter.in.web.ValidationException;
import com.kjh.auth.common.adapter.in.web.dto.ErrorResponse;
import com.kjh.auth.common.adapter.in.web.dto.FieldError;
import com.kjh.auth.common.adapter.in.web.dto.SuccessResponse;
import com.kjh.auth.withdrawal.application.exception.WithdrawalException;
import com.kjh.auth.withdrawal.application.port.in.WithdrawAccountUseCase;
import com.kjh.auth.withdrawal.adapter.in.web.docs.WithdrawalApiDocumentation;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Collections;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.ObjectMapper;

@RestController
@ConditionalOnProperty(name = "auth.login.jwt.enabled", havingValue = "true")
public final class WithdrawalController {
    private final WithdrawAccountUseCase withdrawal;
    private final JsonObjectBodyReader bodyReader;

    public WithdrawalController(WithdrawAccountUseCase withdrawal, ObjectMapper json) {
        this.withdrawal = withdrawal;
        bodyReader = new JsonObjectBodyReader(json);
    }

    @WithdrawalApiDocumentation
    @PostMapping("/api/auth/withdrawal")
    public ResponseEntity<SuccessResponse> withdraw(HttpServletRequest request, HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
        var headers = Collections.list(request.getHeaders("Authorization"));
        if (headers.size() != 1 || !headers.get(0).startsWith("Bearer ")) {
            throw new WithdrawalException(WithdrawalException.Error.AUTHENTICATION_REQUIRED);
        }
        var body = bodyReader.read(request);
        // Social accounts send {}; the service decides whether a password is required.
        String password = null;
        if (!body.isEmpty()) {
            if (body.size() != 1 || !(body.get("password") instanceof String value)) {
                throw new ValidationException(List.of(new FieldError("password", "현재 비밀번호를 입력해 주세요.")));
            }
            password = value;
        }
        withdrawal.withdraw(headers.get(0).substring(7), password);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new SuccessResponse(200, null));
    }

    @ExceptionHandler(WithdrawalException.class)
    public ResponseEntity<ErrorResponse> withdrawalError(WithdrawalException exception) {
        int status = switch (exception.error()) {
            case AUTHENTICATION_REQUIRED, INVALID_PASSWORD, REAUTHENTICATION_REQUIRED -> 401;
            case SERVICE_UNAVAILABLE -> 503;
        };
        String message = switch (exception.error()) {
            case AUTHENTICATION_REQUIRED -> "다시 로그인한 후 시도해 주세요.";
            case INVALID_PASSWORD -> "현재 비밀번호를 확인해 주세요.";
            case REAUTHENTICATION_REQUIRED -> "본인 확인을 위해 소셜 계정으로 다시 로그인한 후 탈퇴해 주세요.";
            case SERVICE_UNAVAILABLE -> "일시적으로 탈퇴를 처리할 수 없습니다. 잠시 후 다시 시도해 주세요.";
        };
        return ResponseEntity.status(status).cacheControl(CacheControl.noStore())
                .body(new ErrorResponse(status, exception.error().name(), message, null));
    }
}
