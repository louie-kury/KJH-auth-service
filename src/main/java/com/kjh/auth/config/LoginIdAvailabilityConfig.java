package com.kjh.auth.config;

import com.kjh.auth.account.adapter.out.mysql.LoginIdLookupAdapter;
import com.kjh.auth.account.adapter.out.mysql.LoginCredentialRepository;
import com.kjh.auth.signup.application.port.in.LoginIdAvailabilityUseCase;
import com.kjh.auth.signup.application.service.LoginIdAvailabilityService;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class LoginIdAvailabilityConfig {
    @Bean
    LoginIdAvailabilityUseCase loginIdAvailabilityUseCase(LoginCredentialRepository credentials) {
        return new LoginIdAvailabilityService(new LoginIdLookupAdapter(credentials));
    }
}
