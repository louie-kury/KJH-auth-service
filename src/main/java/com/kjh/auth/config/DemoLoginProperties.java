package com.kjh.auth.config;

import java.time.Instant;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** 발표용 계정의 동시 로그인 허용 설정. 로그인 ID와 종료 시각은 함께 설정해야 한다. */
@ConfigurationProperties("auth.login.demo")
record DemoLoginProperties(String loginId, String expiresAt) {
    DemoLoginProperties {
        loginId = loginId == null ? "" : loginId;
        expiresAt = expiresAt == null ? "" : expiresAt;
        if (loginId.isBlank() != expiresAt.isBlank()) {
            throw new IllegalArgumentException("Demo login ID and expiration must be configured together");
        }
    }

    boolean isConfigured() {
        return !loginId.isBlank();
    }

    Instant deadline() {
        return Instant.parse(expiresAt);
    }
}
