package com.kjh.auth.login.adapter.in.web;

import com.kjh.auth.login.adapter.in.web.docs.JwksApiDocumentation;

import com.kjh.auth.login.application.port.in.JwtPublicKeys;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@ConditionalOnProperty(name = "auth.login.jwt.enabled", havingValue = "true")
public final class JwksController {
    private final JwtPublicKeys keys;

    public JwksController(JwtPublicKeys keys) {
        this.keys = keys;
    }

    @JwksApiDocumentation
    @GetMapping("/.well-known/jwks.json")
    public Map<String, Object> jwks() {
        return keys.publicJwks();
    }
}
