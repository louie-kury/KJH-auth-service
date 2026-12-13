package com.kjh.auth.account.adapter.in.web;

import com.kjh.auth.account.adapter.in.web.docs.MyAccountApiDocumentation;
import com.kjh.auth.account.adapter.in.web.docs.UpdateMyAccountApiDocumentation;
import com.kjh.auth.account.application.port.in.dto.UpdateMyAccountCommand;
import com.kjh.auth.account.application.exception.MyAccountException;
import com.kjh.auth.account.application.port.in.MyAccountUseCase;
import com.kjh.auth.common.adapter.in.web.JsonObjectBodyReader;
import com.kjh.auth.common.adapter.in.web.ValidationException;
import com.kjh.auth.common.adapter.in.web.dto.ErrorResponse;
import com.kjh.auth.common.adapter.in.web.dto.SuccessResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Collections;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.ObjectMapper;

@RestController
@ConditionalOnProperty(name = "auth.login.jwt.enabled", havingValue = "true")
public final class MyAccountController {
    private static final Logger LOGGER = LoggerFactory.getLogger(MyAccountController.class);
    private final MyAccountUseCase accounts;
    private final JsonObjectBodyReader bodyReader;

    public MyAccountController(MyAccountUseCase accounts, ObjectMapper json) {
        this.accounts = accounts;
        bodyReader = new JsonObjectBodyReader(json);
    }

    @MyAccountApiDocumentation
    @GetMapping("/api/auth/accounts/me")
    public ResponseEntity<SuccessResponse> me(HttpServletRequest request, HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
        var account = MyAccountResponse.from(accounts.find(accessToken(request)));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new SuccessResponse(200, account));
    }

    @UpdateMyAccountApiDocumentation
    @PatchMapping("/api/auth/accounts/me")
    public ResponseEntity<SuccessResponse> update(HttpServletRequest request, HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
        String token = accessToken(request);
        var body = bodyReader.read(request);
        if (body.isEmpty() || !Set.of("name", "phoneNumber", "address").containsAll(body.keySet())
                || body.values().stream().anyMatch(value -> !(value instanceof String))) {
            throw new ValidationException(null);
        }
        UpdateMyAccountCommand command;
        try {
            command = new UpdateMyAccountCommand((String) body.get("name"), (String) body.get("phoneNumber"),
                    (String) body.get("address"));
        } catch (IllegalArgumentException exception) {
            throw new ValidationException(null);
        }
        var account = MyAccountResponse.from(accounts.update(token, command));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new SuccessResponse(200, account));
    }

    private static String accessToken(HttpServletRequest request) {
        var headers = Collections.list(request.getHeaders("Authorization"));
        if (headers.size() != 1 || !headers.get(0).startsWith("Bearer ")) {
            throw new MyAccountException(MyAccountException.Error.AUTHENTICATION_REQUIRED);
        }
        return headers.get(0).substring(7);
    }

    @ExceptionHandler(MyAccountException.class)
    public ResponseEntity<ErrorResponse> myAccountError(MyAccountException exception, HttpServletRequest request) {
        return switch (exception.error()) {
            case AUTHENTICATION_REQUIRED -> error(401, exception, "다시 로그인한 후 시도해 주세요.");
            case SERVICE_UNAVAILABLE -> {
                // Cause class only: the account ID and personal data stay out of logs.
                LOGGER.warn("My account operation unavailable ({})", exception.getCause() == null
                        ? "unknown" : exception.getCause().getClass().getSimpleName());
                String action = "PATCH".equals(request.getMethod()) ? "수정" : "조회";
                yield error(503, exception, "일시적으로 계정 정보를 " + action
                        + "할 수 없습니다. 잠시 후 다시 시도해 주세요.");
            }
        };
    }

    private static ResponseEntity<ErrorResponse> error(int status, MyAccountException exception, String message) {
        return ResponseEntity.status(status).cacheControl(CacheControl.noStore())
                .body(new ErrorResponse(status, exception.error().name(), message, null));
    }
}
