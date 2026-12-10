package com.kjh.auth.config;

import com.kjh.auth.signup.adapter.out.http.GatewayMemberProfileAdapter;
import com.kjh.auth.signup.application.port.in.NicknameAvailabilityUseCase;
import com.kjh.auth.signup.application.service.NicknameAvailabilityService;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class NicknameAvailabilityConfig {
    @Bean
    NicknameAvailabilityUseCase nicknameAvailabilityUseCase(GatewayMemberProfileAdapter gateway) {
        return new NicknameAvailabilityService(gateway);
    }
}
