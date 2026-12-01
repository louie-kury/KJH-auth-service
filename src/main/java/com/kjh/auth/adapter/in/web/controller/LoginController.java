package com.kjh.auth.adapter.in.web.controller;

import com.kjh.auth.adapter.in.web.LoginClientIp;
import com.kjh.auth.adapter.in.web.mapper.LoginWebMapper;
import com.kjh.auth.adapter.in.web.vo.LoginRequestVo;
import com.kjh.auth.adapter.in.web.vo.LoginResponseVo;
import com.kjh.auth.adapter.in.web.vo.SuccessResponseVo;
import com.kjh.auth.application.port.in.command.LoginUseCase;
import com.kjh.auth.application.port.in.dto.LoginResult;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@ConditionalOnProperty(name = "auth.login.jwt.enabled", havingValue = "true")
public final class LoginController {
    private final LoginWebMapper mapper;
    private final LoginUseCase login;
    private final LoginClientIp clientIp;

    public LoginController(LoginUseCase login, LoginWebMapper mapper,
            @Value("${auth.login.trusted-peers}") String trustedPeers) {
        this.login = login;
        this.mapper = mapper;
        this.clientIp = new LoginClientIp(trustedPeers);
    }

    // 본문 파싱에 실패하는 요청도 제한에 포함되도록 MVC 인자 바인딩 전에 집계한다.
    @ModelAttribute
    public void countLoginRequest(HttpServletRequest request) {
        login.countRequest(clientIp.from(request));
    }

    @PostMapping("/api/auth/login")
    public ResponseEntity<SuccessResponseVo<LoginResponseVo>> login(LoginRequestVo body) {
        LoginResult result = login.authenticate(mapper.toCommand(body));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new SuccessResponseVo<>(200, mapper.toResponse(result)));
    }
}
