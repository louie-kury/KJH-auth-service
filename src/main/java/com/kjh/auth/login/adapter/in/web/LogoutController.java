package com.kjh.auth.login.adapter.in.web;

import com.kjh.auth.common.adapter.in.web.JsonObjectBodyReader;
import com.kjh.auth.common.adapter.in.web.dto.SuccessResponse;
import com.kjh.auth.login.adapter.in.web.docs.LogoutApiDocumentation;
import com.kjh.auth.login.application.port.in.LogoutUseCase;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.ObjectMapper;

@RestController
@ConditionalOnProperty(name = "auth.login.jwt.enabled", havingValue = "true")
public final class LogoutController {
    private final LogoutUseCase logout;
    private final JsonObjectBodyReader bodyReader;

    public LogoutController(LogoutUseCase logout, ObjectMapper json) {
        this.logout = logout;
        this.bodyReader = new JsonObjectBodyReader(json);
    }

    @LogoutApiDocumentation
    @PostMapping("/api/auth/logout")
    public ResponseEntity<SuccessResponse> logout(HttpServletRequest request) {
        logout.logout(SessionWebMapper.refreshToken(bodyReader.read(request)));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new SuccessResponse(200, null));
    }
}
