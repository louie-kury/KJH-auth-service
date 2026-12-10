package com.kjh.auth.config;

import com.kjh.auth.common.adapter.out.crypto.Argon2PasswordHashAdapter;
import com.kjh.auth.account.adapter.out.mysql.CaregiverAccountStoreAdapter;
import com.kjh.auth.account.adapter.out.mysql.AccountRepository;
import com.kjh.auth.account.adapter.out.mysql.LoginCredentialRepository;
import com.kjh.auth.account.adapter.out.mysql.UserProfileRepository;
import com.kjh.auth.signup.adapter.out.redis.SignupEmailProofAdapter;
import com.kjh.auth.signup.application.port.in.CaregiverSignupUseCase;
import com.kjh.auth.signup.application.service.CaregiverSignupService;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.transaction.PlatformTransactionManager;

import java.time.Clock;
import java.time.ZoneId;

@Configuration(proxyBeanMethods = false)
class CaregiverSignupConfig {
    @Bean
    Clock caregiverSignupClock() {
        return Clock.system(ZoneId.of("Asia/Seoul"));
    }

    @Bean
    CaregiverSignupUseCase caregiverSignupUseCase(StringRedisTemplate redis, AccountRepository accounts,
            LoginCredentialRepository credentials, UserProfileRepository profiles,
            PlatformTransactionManager transactionManager, Clock caregiverSignupClock,
            com.kjh.auth.signup.application.service.MemberProfileSetupService memberProfiles) {
        return new CaregiverSignupService(new SignupEmailProofAdapter(redis), new Argon2PasswordHashAdapter(),
                new CaregiverAccountStoreAdapter(accounts, credentials, profiles, transactionManager), caregiverSignupClock, memberProfiles);
    }
}
