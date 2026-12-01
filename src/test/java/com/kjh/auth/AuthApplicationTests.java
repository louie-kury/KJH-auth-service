package com.kjh.auth;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import com.kjh.auth.application.port.in.command.CaregiverSignupUseCase;
import com.kjh.auth.application.port.in.query.LoginIdAvailabilityUseCase;
import com.kjh.auth.application.port.in.query.NicknameAvailabilityUseCase;
import com.kjh.auth.application.port.in.command.SignupEmailVerificationUseCase;
import com.kjh.auth.application.port.out.VerificationEmailSender;
import com.kjh.auth.application.port.out.EmailLookupPort;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = {
        "spring.autoconfigure.exclude=org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration",
        "spring.flyway.enabled=false"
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

    @Autowired
    private RequestMappingHandlerMapping mappings;

    @Test
    void signupValidationUsesTheRegisteredExceptionHandler(@Autowired WebApplicationContext context) throws Exception {
        var mvc = MockMvcBuilders.webAppContextSetup(context).build();
        mvc.perform(post("/api/auth/signup/login-id/check")
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.details[0].field").value("loginId"));
    }

    @Test
    void contextLoads() {
        assertThat(mappings.getHandlerMethods().keySet().stream()
                .flatMap(mapping -> mapping.getPatternValues().stream()))
                .contains("/api/auth/signup/email/code", "/api/auth/signup/email/verify",
                        "/api/auth/signup/email/proof/revoke", "/api/auth/signup/login-id/check", "/api/auth/signup/nickname/check",
                        "/api/auth/signup/caregiver");
    }
}
