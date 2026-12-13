package com.kjh.auth.login.adapter.in.web;

import com.kjh.auth.common.adapter.in.web.JsonObjectBodyReader;
import com.kjh.auth.common.adapter.in.web.ValidationException;
import com.kjh.auth.common.adapter.in.web.dto.ErrorResponse;
import com.kjh.auth.common.adapter.in.web.dto.FieldError;
import com.kjh.auth.common.adapter.in.web.dto.SuccessResponse;
import com.kjh.auth.account.domain.Email;
import com.kjh.auth.login.application.port.in.BffSessionUseCase;
import com.kjh.auth.login.application.port.out.AccessTokenVerifier.InvalidAccessTokenException;
import com.kjh.auth.login.application.port.out.BffSessionStorePort;
import com.kjh.auth.login.domain.BffSession;
import io.swagger.v3.oas.annotations.Hidden;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.ObjectMapper;

@Hidden
@RestController
@ConditionalOnProperty(name = "auth.login.jwt.enabled", havingValue = "true")
public final class BffSessionController {
    private final BffSessionUseCase sessions;
    private final JsonObjectBodyReader bodies;

    public BffSessionController(BffSessionUseCase sessions, ObjectMapper json) {
        this.sessions = sessions;
        this.bodies = new JsonObjectBodyReader(json);
    }

    @PostMapping("/api/auth/bff-sessions")
    public ResponseEntity<SuccessResponse> create(HttpServletRequest request) {
        var body = bodies.read(request);
        String accessToken = text(body, "accessToken", 8192, false);
        if (accessToken.chars().anyMatch(c -> c < 33 || c > 126)) {
            throw invalid("accessToken");
        }
        if (!(body.get("user") instanceof Map<?, ?> user)) {
            throw invalid("user");
        }
        var accountId = SessionWebMapper.uuid(Map.of("id", text(user, "id", 36, false)), "id");
        String email;
        try {
            email = new Email(text(user, "email", 254, false)).value();
        } catch (IllegalArgumentException exception) {
            throw invalid("email");
        }
        var snapshot = new BffSession.User(accountId, email,
                text(user, "name", 100, true), text(user, "profileImageUrl", 2048, true));
        var created = sessions.create(accessToken, SessionWebMapper.refreshToken(body), snapshot);
        return ResponseEntity.status(201).cacheControl(CacheControl.noStore())
                .body(new SuccessResponse(201, created));
    }

    @PostMapping("/api/auth/bff-sessions/read")
    public ResponseEntity<?> read(HttpServletRequest request) {
        var session = sessions.read(SessionWebMapper.sessionId(bodies.read(request)));
        if (session.isEmpty()) {
            return ResponseEntity.status(404).cacheControl(CacheControl.noStore()).body(
                    new ErrorResponse(404, "BFF_SESSION_NOT_FOUND", "로그인 세션이 없거나 만료되었습니다.", null));
        }
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new SuccessResponse(200, session.get()));
    }

    @PostMapping("/api/auth/bff-sessions/delete")
    public ResponseEntity<Void> delete(HttpServletRequest request) {
        sessions.delete(SessionWebMapper.sessionId(bodies.read(request)));
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }

    @ExceptionHandler(InvalidAccessTokenException.class)
    public ResponseEntity<ErrorResponse> invalidAccessToken() {
        return ResponseEntity.status(401).cacheControl(CacheControl.noStore()).body(
                new ErrorResponse(401, "ACCESS_TOKEN_INVALID", "로그인 인증을 확인할 수 없습니다.", null));
    }

    @ExceptionHandler(BffSessionStorePort.UnavailableException.class)
    public ResponseEntity<ErrorResponse> unavailable() {
        return ResponseEntity.status(503).cacheControl(CacheControl.noStore()).body(
                new ErrorResponse(503, "SERVICE_UNAVAILABLE", "로그인 세션을 처리하지 못했습니다. 잠시 후 다시 시도해 주세요.", null));
    }

    private static String text(Map<?, ?> body, String field, int maxLength, boolean allowEmpty) {
        if (body.get(field) instanceof String value && value.length() <= maxLength
                && (allowEmpty || !value.isBlank())) {
            return value;
        }
        throw invalid(field);
    }

    private static ValidationException invalid(String field) {
        return new ValidationException(List.of(new FieldError(field, "올바른 세션 정보를 입력해 주세요.")));
    }
}
