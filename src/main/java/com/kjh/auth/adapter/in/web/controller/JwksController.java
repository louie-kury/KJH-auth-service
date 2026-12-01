package com.kjh.auth.adapter.in.web.controller;

import com.kjh.auth.adapter.in.web.vo.JwksResponseVo;
import com.kjh.auth.application.port.in.query.JwtPublicKeys;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.ObjectMapper;

@RestController
@ConditionalOnProperty(name = "auth.login.jwt.enabled", havingValue = "true")
public final class JwksController {
    private final JwtPublicKeys keys;

    private final ObjectMapper json;

    public JwksController(JwtPublicKeys keys, ObjectMapper json) {
        this.keys = keys;
        this.json = json;
    }

    @GetMapping("/.well-known/jwks.json")
    public JwksResponseVo jwks() {
        return json.convertValue(keys.publicJwks(), JwksResponseVo.class);
    }
}
