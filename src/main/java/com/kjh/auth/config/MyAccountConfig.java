package com.kjh.auth.config;

import com.kjh.auth.account.adapter.out.mysql.AccountRepository;
import com.kjh.auth.account.adapter.out.mysql.MysqlMyAccountLookup;
import com.kjh.auth.account.application.service.MyAccountService;
import com.kjh.auth.login.application.port.out.AccessTokenVerifier;
import com.kjh.auth.login.application.port.out.SessionStorePort;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "auth.login.jwt.enabled", havingValue = "true")
class MyAccountConfig {
    @Bean
    MyAccountService myAccountService(AccessTokenVerifier tokens, SessionStorePort sessions,
            AccountRepository accounts) {
        return new MyAccountService(tokens, sessions, new MysqlMyAccountLookup(accounts));
    }
}
