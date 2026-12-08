package com.kjh.auth.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.boot.jdbc.autoconfigure.DataSourceProperties;
import org.springframework.core.env.SystemEnvironmentPropertySource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mock.env.MockEnvironment;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class RuntimeSettingsTest {
    @Test
    void missingOptionalInputsUseSafeDefaults() throws Exception {
        var environment = environment(Map.of());

        assertThat(environment.getProperty("auth.member.allow-internal-http", Boolean.class)).isFalse();
        assertThat(environment.getProperty("auth.member.gateway-url")).isEmpty();
        assertThat(environment.getProperty("auth.member.service-key")).isEmpty();
        assertThat(environment.getProperty("auth.member.retry-enabled", Boolean.class)).isTrue();
        assertThat(environment.getProperty("auth.member.retry-delay-ms", Long.class)).isEqualTo(15000L);
        assertThat(environment.getProperty("auth.signup.email.global-send-limit-per-minute", Integer.class))
                .isEqualTo(100);
        assertThat(environment.getProperty("auth.signup.email.global-verification-limit-per-minute", Integer.class))
                .isEqualTo(600);
        assertThat(new MemberProfileConfig().memberProfileGateway(
                environment.getProperty("auth.member.gateway-url"),
                environment.getProperty("auth.member.service-key"),
                environment.getProperty("auth.member.allow-internal-http", Boolean.class))).isNotNull();
    }

    @Test
    void suppliedInputsOverrideDefaultsAndStandardDatasourceNamesStillBind() throws Exception {
        var environment = environment(Map.of(
                "SPRING_DATASOURCE_URL", "jdbc:mysql://mysql:3306/svc_identity",
                "SPRING_DATASOURCE_USERNAME", "fixture-user",
                "SPRING_DATASOURCE_PASSWORD", "fixture-password",
                "ALLOW_HTTP", "true",
                "MEMBER_PROFILE_CREATION_RETRY_ENABLED", "false",
                "MEMBER_PROFILE_CREATION_RETRY_DELAY_MS", "2500",
                "AUTH_SIGNUP_EMAIL_CODE_SEND_GLOBAL_LIMIT_PER_MINUTE", "50",
                "AUTH_SIGNUP_EMAIL_CODE_VERIFICATION_GLOBAL_LIMIT_PER_MINUTE", "300"));
        var datasource = Binder.get(environment).bind("spring.datasource", DataSourceProperties.class).get();

        assertThat(datasource.getUrl()).isEqualTo("jdbc:mysql://mysql:3306/svc_identity");
        assertThat(datasource.getUsername()).isEqualTo("fixture-user");
        assertThat(datasource.getPassword()).isEqualTo("fixture-password");
        assertThat(environment.getProperty("auth.member.allow-internal-http", Boolean.class)).isTrue();
        assertThat(environment.getProperty("auth.member.retry-enabled", Boolean.class)).isFalse();
        assertThat(environment.getProperty("auth.member.retry-delay-ms", Long.class)).isEqualTo(2500L);
        assertThat(environment.getProperty("auth.signup.email.global-send-limit-per-minute", Integer.class))
                .isEqualTo(50);
        assertThat(environment.getProperty("auth.signup.email.global-verification-limit-per-minute", Integer.class))
                .isEqualTo(300);
    }

    private MockEnvironment environment(Map<String, Object> inputs) throws Exception {
        var environment = new MockEnvironment();
        var baseSettings = new YamlPropertySourceLoader().load("application", new ClassPathResource("application.yml"));
        environment.getPropertySources().addLast(baseSettings.get(0));
        environment.getPropertySources().addFirst(new SystemEnvironmentPropertySource("compose", inputs));
        return environment;
    }
}
