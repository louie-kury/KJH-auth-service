package com.kjh.auth.config;

import com.kjh.auth.adapter.out.mysql.NicknameLookupAdapter;
import com.kjh.auth.adapter.out.mysql.repository.UserProfileRepository;
import com.kjh.auth.application.port.in.query.NicknameAvailabilityUseCase;
import com.kjh.auth.application.service.query.NicknameAvailabilityService;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class NicknameAvailabilityConfig {
    @Bean
    NicknameAvailabilityUseCase nicknameAvailabilityUseCase(UserProfileRepository profiles) {
        return new NicknameAvailabilityService(new NicknameLookupAdapter(profiles));
    }
}
