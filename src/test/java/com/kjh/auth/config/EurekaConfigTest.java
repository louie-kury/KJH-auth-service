package com.kjh.auth.config;

import com.netflix.discovery.EurekaClient;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.cloud.commons.util.UtilAutoConfiguration;
import org.springframework.cloud.netflix.eureka.EurekaClientAutoConfiguration;
import org.springframework.cloud.netflix.eureka.EurekaClientConfigBean;
import org.springframework.cloud.netflix.eureka.EurekaInstanceConfigBean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class EurekaConfigTest {
    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withInitializer(new ConfigDataApplicationContextInitializer())
            .withConfiguration(AutoConfigurations.of(UtilAutoConfiguration.class, EurekaClientAutoConfiguration.class))
            .withPropertyValues("spring.config.import=", "spring.cloud.service-registry.auto-registration.enabled=false");

    @Test
    void disablesEurekaByDefaultAndWithLocalProfile() {
        for (String profile : new String[] {"default", "local"}) {
            contextRunner.withPropertyValues("spring.profiles.active=" + profile).run(context -> {
                assertThat(context).hasNotFailed().doesNotHaveBean(EurekaClient.class)
                        .doesNotHaveBean(EurekaClientConfigBean.class);
                assertThat(context.getEnvironment().getProperty("eureka.client.enabled", Boolean.class)).isFalse();
            });
        }
    }

    @Test
    void configuresDockerRegistrationFromComposeInputs() {
        contextRunner.withBean(EurekaClient.class, () -> mock(EurekaClient.class))
                .withPropertyValues("spring.profiles.active=docker",
                        "EUREKA_CLIENT_SERVICEURL_DEFAULTZONE=http://eureka:8761/eureka/",
                        "EUREKA_INSTANCE_HOSTNAME=auth-container", "server.port=18080")
                .run(context -> {
                    assertThat(context).hasNotFailed().hasSingleBean(EurekaClientConfigBean.class)
                            .hasSingleBean(EurekaInstanceConfigBean.class);
                    var client = context.getBean(EurekaClientConfigBean.class);
                    var instance = context.getBean(EurekaInstanceConfigBean.class);

                    assertThat(client.isEnabled()).isTrue();
                    assertThat(client.shouldRegisterWithEureka()).isTrue();
                    assertThat(client.shouldFetchRegistry()).isFalse();
                    assertThat(client.getEurekaServerServiceUrls("defaultZone"))
                            .containsExactly("http://eureka:8761/eureka/");
                    assertThat(instance.getAppname()).isEqualTo("auth-service");
                    assertThat(instance.getHostname()).isEqualTo("auth-container");
                    assertThat(instance.getNonSecurePort()).isEqualTo(18080);
                    assertThat(instance.isPreferIpAddress()).isFalse();
                });
    }
}
