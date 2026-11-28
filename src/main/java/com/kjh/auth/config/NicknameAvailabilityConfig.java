package com.kjh.auth.config;

import com.kjh.auth.adapter.out.mysql.NicknameLookupAdapter;
import com.kjh.auth.application.port.in.NicknameAvailabilityUseCase;
import com.kjh.auth.application.service.NicknameAvailabilityService;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;

@Configuration(proxyBeanMethods = false)
class NicknameAvailabilityConfig {
    @Bean
    NicknameAvailabilityUseCase nicknameAvailabilityUseCase(JdbcClient jdbc) {
        return new NicknameAvailabilityService(new NicknameLookupAdapter(jdbc));
    }
}
