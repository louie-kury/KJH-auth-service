package com.kjh.auth.login.adapter.in.web;

import com.kjh.auth.common.adapter.in.web.JsonObjectBodyReader;
import com.kjh.auth.common.adapter.in.web.dto.RefreshResponse;
import com.kjh.auth.common.adapter.in.web.dto.SuccessResponse;
import com.kjh.auth.login.adapter.in.web.docs.RefreshApiDocumentation;
import com.kjh.auth.login.application.port.in.RefreshUseCase;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Collections;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.ObjectMapper;

@RestController
@ConditionalOnProperty(name = "auth.login.jwt.enabled", havingValue = "true")
public final class RefreshController {
    private final RefreshUseCase refresh;
    private final JsonObjectBodyReader bodyReader;

    public RefreshController(RefreshUseCase refresh, ObjectMapper json) {
        this.refresh = refresh;
        this.bodyReader = new JsonObjectBodyReader(json);
    }

    @RefreshApiDocumentation
    @PostMapping("/api/auth/refresh")
    public ResponseEntity<SuccessResponse> refresh(HttpServletRequest request) {
        var body = bodyReader.read(request);
        // shortcut: the key is only validated; same-key replay within 60 seconds is follow-up work.
        var keys = Collections.list(request.getHeaders("Idempotency-Key"));
        SessionWebMapper.uuid(keys.size() == 1 ? keys.get(0) : null, "Idempotency-Key");
        var result = refresh.refresh(SessionWebMapper.refreshToken(body));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new SuccessResponse(200,
                new RefreshResponse(result.accessToken(), result.refreshToken(), result.sessionId(),
                        result.accessTokenExpiresAt(), result.sessionExpiresAt())));
    }
}
