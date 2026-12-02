package com.kjh.auth.config;

import com.kjh.auth.account.adapter.out.mysql.NicknameLookupAdapter;
import com.kjh.auth.account.adapter.out.mysql.UserProfileRepository;
import com.kjh.auth.signup.application.port.in.NicknameAvailabilityUseCase;
import com.kjh.auth.signup.application.service.NicknameAvailabilityService;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class NicknameAvailabilityConfig {
    @Bean
    NicknameAvailabilityUseCase nicknameAvailabilityUseCase(UserProfileRepository profiles) {
        return new NicknameAvailabilityService(new NicknameLookupAdapter(profiles));
    }
}
