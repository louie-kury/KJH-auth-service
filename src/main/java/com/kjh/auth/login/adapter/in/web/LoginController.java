package com.kjh.auth.login.adapter.in.web;

import com.kjh.auth.common.adapter.in.web.JsonObjectBodyReader;

import com.kjh.auth.login.adapter.in.web.docs.LoginApiDocumentation;
import com.kjh.auth.common.adapter.in.web.dto.SuccessResponse;
import com.kjh.auth.login.application.port.in.LoginUseCase;
import com.kjh.auth.login.application.port.in.dto.LoginResult;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.ObjectMapper;

@RestController
@ConditionalOnProperty(name = "auth.login.jwt.enabled", havingValue = "true")
public final class LoginController {
    private final LoginUseCase login;
    private final JsonObjectBodyReader bodyReader;
    private final LoginClientIp clientIp;

    public LoginController(LoginUseCase login, ObjectMapper json,
            @Value("${auth.login.trusted-peers}") String trustedPeers) {
        this.login = login;
        this.bodyReader = new JsonObjectBodyReader(json);
        this.clientIp = new LoginClientIp(trustedPeers);
    }

    @LoginApiDocumentation
    @PostMapping("/api/auth/login")
    public ResponseEntity<SuccessResponse> login(HttpServletRequest request) {
        login.countRequest(clientIp.from(request));
        LoginResult result = login.authenticate(LoginWebMapper.toCommand(bodyReader.read(request)));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new SuccessResponse(200, LoginWebMapper.toResponse(result)));
    }
}
