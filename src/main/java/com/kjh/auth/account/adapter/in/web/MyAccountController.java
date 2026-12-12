package com.kjh.auth.account.adapter.in.web;

import com.kjh.auth.account.adapter.in.web.docs.MyAccountApiDocumentation;
import com.kjh.auth.account.application.exception.MyAccountException;
import com.kjh.auth.account.application.port.in.MyAccountUseCase;
import com.kjh.auth.common.adapter.in.web.dto.ErrorResponse;
import com.kjh.auth.common.adapter.in.web.dto.SuccessResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Collections;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@ConditionalOnProperty(name = "auth.login.jwt.enabled", havingValue = "true")
public final class MyAccountController {
    private static final Logger LOGGER = LoggerFactory.getLogger(MyAccountController.class);
    private final MyAccountUseCase accounts;

    public MyAccountController(MyAccountUseCase accounts) {
        this.accounts = accounts;
    }

    @MyAccountApiDocumentation
    @GetMapping("/api/auth/accounts/me")
    public ResponseEntity<SuccessResponse> me(HttpServletRequest request, HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
        var headers = Collections.list(request.getHeaders("Authorization"));
        if (headers.size() != 1 || !headers.get(0).startsWith("Bearer ")) {
            throw new MyAccountException(MyAccountException.Error.AUTHENTICATION_REQUIRED);
        }
        var account = MyAccountResponse.from(accounts.find(headers.get(0).substring(7)));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new SuccessResponse(200, account));
    }

    @ExceptionHandler(MyAccountException.class)
    public ResponseEntity<ErrorResponse> myAccountError(MyAccountException exception) {
        return switch (exception.error()) {
            case AUTHENTICATION_REQUIRED -> error(401, exception, "다시 로그인한 후 시도해 주세요.");
            case SERVICE_UNAVAILABLE -> {
                // Cause class only: the account ID and personal data stay out of logs.
                LOGGER.warn("My account lookup unavailable ({})", exception.getCause() == null
                        ? "unknown" : exception.getCause().getClass().getSimpleName());
                yield error(503, exception, "일시적으로 계정 정보를 조회할 수 없습니다. 잠시 후 다시 시도해 주세요.");
            }
        };
    }

    private static ResponseEntity<ErrorResponse> error(int status, MyAccountException exception, String message) {
        return ResponseEntity.status(status).cacheControl(CacheControl.noStore())
                .body(new ErrorResponse(status, exception.error().name(), message, null));
    }
}
