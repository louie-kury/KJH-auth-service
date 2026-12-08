package com.kjh.auth;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import com.kjh.auth.signup.application.port.in.CaregiverSignupUseCase;
import com.kjh.auth.signup.application.port.in.LoginIdAvailabilityUseCase;
import com.kjh.auth.signup.application.port.in.NicknameAvailabilityUseCase;
import com.kjh.auth.signup.application.port.in.SignupEmailVerificationUseCase;
import com.kjh.auth.signup.application.port.out.VerificationEmailSender;
import com.kjh.auth.signup.application.port.out.EmailLookupPort;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = {
        "spring.autoconfigure.exclude=org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration",
        "spring.flyway.enabled=false",
        "auth.login.jwt.enabled=false",
        "auth.member.retry-enabled=false",
        "auth.member.gateway-url=",
        "auth.member.service-key=",
        "auth.member.allow-internal-http=false",
        "auth.signup.email.global-send-limit-per-minute=100",
        "auth.signup.email.global-verification-limit-per-minute=600"
})
class AuthApplicationTests {

    @MockitoBean
    private CaregiverSignupUseCase caregiverSignup;

    @MockitoBean
    private SignupEmailVerificationUseCase verification;

    @MockitoBean
    private LoginIdAvailabilityUseCase loginIdAvailability;

    @MockitoBean
    private NicknameAvailabilityUseCase nicknameAvailability;

    @MockitoBean
    private VerificationEmailSender sender;

    @MockitoBean
    private EmailLookupPort emails;

    @MockitoBean
    private com.kjh.auth.signup.application.port.out.ProfileSetupStore profileSetups;

    @Autowired
    private RequestMappingHandlerMapping mappings;

    @Test
    void contextLoads() {
        assertThat(mappings.getHandlerMethods().keySet().stream()
                .flatMap(mapping -> mapping.getPatternValues().stream()))
                .contains("/api/auth/signup/email/code", "/api/auth/signup/email/verify",
                        "/api/auth/signup/login-id/check", "/api/auth/signup/nickname/check",
                        "/api/auth/signup/caregiver");
        assertThat(mappings.getHandlerMethods().keySet().stream()
                .flatMap(mapping -> mapping.getPatternValues().stream()))
                .noneMatch(path -> path.startsWith("/api/v1/auth/"));
    }
}
