package com.kjh.auth.config;

import com.kjh.auth.adapter.out.mysql.LoginIdLookupAdapter;
import com.kjh.auth.application.port.in.LoginIdAvailabilityUseCase;
import com.kjh.auth.application.service.LoginIdAvailabilityService;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;

@Configuration(proxyBeanMethods = false)
class LoginIdAvailabilityConfig {
    @Bean
    LoginIdAvailabilityUseCase loginIdAvailabilityUseCase(JdbcClient jdbc) {
        return new LoginIdAvailabilityService(new LoginIdLookupAdapter(jdbc));
    }
}
