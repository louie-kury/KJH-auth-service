package com.kjh.auth.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MemberProfileConfigTest {
    private static final String KEY = "local-test-dedicated-auth-service-key";
    private final MemberProfileConfig config = new MemberProfileConfig();

    @ParameterizedTest
    @ValueSource(strings = {"http://gateway.example.test", "https://gateway.example.test/path",
            "https://user:pass@gateway.example.test", "https://gateway.example.test?key=x",
            "https://gateway.example.test#fragment", "file:///tmp/gateway"})
    void rejectsUnprotectedOrAmbiguousGatewayOrigins(String url) {
        assertThatThrownBy(() -> config.memberProfileGateway(url, KEY)).isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"short", "local-test-key with-a-space-1234567890",
            "local-test-key,with-a-comma-1234567890", "한글을포함하는서비스전용키입니다12345678901234567890"})
    void rejectsMalformedServiceKeys(String key) {
        assertThatThrownBy(() -> config.memberProfileGateway("https://gateway.example.test", key))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void acceptsDeploymentHttpsLocalHttpAndUnconfiguredStartup() {
        assertThat(config.memberProfileGateway("https://gateway.example.test", KEY)).isNotNull();
        assertThat(config.memberProfileGateway("http://127.0.0.1:18080", KEY)).isNotNull();
        assertThat(config.memberProfileGateway("", "")).isNotNull();
    }
}
