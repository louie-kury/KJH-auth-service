package com.kjh.auth.config;

import com.kjh.auth.adapter.in.web.AuthRequestArgumentResolver;
import com.kjh.auth.adapter.in.web.SignupEmailRequestArgumentResolver;
import com.kjh.auth.application.port.in.command.SignupEmailVerificationUseCase;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import tools.jackson.databind.ObjectMapper;

import java.util.List;

@Configuration(proxyBeanMethods = false)
class AuthWebConfig implements WebMvcConfigurer {
    private final AuthRequestArgumentResolver resolver;

    private final SignupEmailRequestArgumentResolver emailResolver;

    AuthWebConfig(ObjectMapper json, @Value("${auth.signup.email.trusted-gateway:}") String gateway,
            SignupEmailVerificationUseCase verification) {
        resolver = new AuthRequestArgumentResolver(json);
        emailResolver = new SignupEmailRequestArgumentResolver(json, gateway, verification);
    }

    @Override
    public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
        resolvers.add(resolver);
        resolvers.add(emailResolver);
    }
}
