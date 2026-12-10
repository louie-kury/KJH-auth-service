package com.kjh.auth.login.adapter.in.web;

import com.kjh.auth.common.adapter.in.web.JsonObjectBodyReader;
import com.kjh.auth.common.adapter.in.web.dto.SuccessResponse;
import com.kjh.auth.login.application.port.in.SessionCheckUseCase;
import com.kjh.auth.login.domain.SessionStatus;
import io.swagger.v3.oas.annotations.Hidden;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.ObjectMapper;

@Hidden
@RestController
@ConditionalOnProperty(name = "auth.login.jwt.enabled", havingValue = "true")
public final class SessionController {
    private final SessionCheckUseCase sessions;
    private final JsonObjectBodyReader bodyReader;

    public SessionController(SessionCheckUseCase sessions, ObjectMapper json) {
        this.sessions = sessions;
        this.bodyReader = new JsonObjectBodyReader(json);
    }

    @PostMapping("/internal/auth/sessions/check")
    public ResponseEntity<SuccessResponse> check(HttpServletRequest request) {
        var body = bodyReader.read(request);
        SessionStatus status = sessions.check(SessionWebMapper.uuid(body, "accountId"),
                SessionWebMapper.uuid(body, "sessionId"));
        boolean active = status == SessionStatus.ACTIVE;
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new SuccessResponse(200, new SessionResponse(active, active ? null : status.name())));
    }

    public record SessionResponse(boolean active, String reason) {
    }
}
