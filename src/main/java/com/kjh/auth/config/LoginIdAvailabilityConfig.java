package com.kjh.auth.config;

import com.kjh.auth.adapter.out.mysql.LoginIdLookupAdapter;
import com.kjh.auth.adapter.out.mysql.repository.LoginCredentialRepository;
import com.kjh.auth.application.port.in.query.LoginIdAvailabilityUseCase;
import com.kjh.auth.application.service.query.LoginIdAvailabilityService;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class LoginIdAvailabilityConfig {
    @Bean
    LoginIdAvailabilityUseCase loginIdAvailabilityUseCase(LoginCredentialRepository credentials) {
        return new LoginIdAvailabilityService(new LoginIdLookupAdapter(credentials));
    }
}
