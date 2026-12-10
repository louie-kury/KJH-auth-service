package com.kjh.auth.recovery.adapter.out.email;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

import com.kjh.auth.account.domain.Email;
import com.kjh.auth.recovery.application.exception.PasswordResetException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class BrevoPasswordResetEmailSenderTest {
    private final RestClient.Builder builder = RestClient.builder().baseUrl("https://api.brevo.com");
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
    private final BrevoPasswordResetEmailSender sender = new BrevoPasswordResetEmailSender(
            builder.build(), "auth@example.com", "test-only-key");

    @Test
    void sendsSixDigitCodeToOwner() {
        server.expect(requestTo("https://api.brevo.com/v3/smtp/email")).andExpect(method(HttpMethod.POST))
                .andExpect(header("api-key", "test-only-key"))
                .andExpect(jsonPath("$.to[0].email").value("guardian@example.com"))
                .andExpect(jsonPath("$.subject").value("비밀번호 재설정 인증번호"))
                .andExpect(jsonPath("$.textContent").value(org.hamcrest.Matchers.containsString("123456")))
                .andExpect(jsonPath("$.htmlContent").doesNotExist())
                .andRespond(withStatus(org.springframework.http.HttpStatus.CREATED)
                        .body("{\"messageId\":\"accepted\"}").contentType(MediaType.APPLICATION_JSON));
        sender.send(new Email("guardian@example.com"), "123456");
        server.verify();
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"messageId\":\"\"}", "null"})
    void missingAcceptanceIsFailure(String body) {
        server.expect(anything()).andRespond(withStatus(org.springframework.http.HttpStatus.CREATED)
                .body(body).contentType(MediaType.APPLICATION_JSON));
        assertThrows(PasswordResetException.class,
                () -> sender.send(new Email("guardian@example.com"), "guardian"));
        server.verify();
    }

    @Test
    void providerFailureIsWrapped() {
        server.expect(anything()).andRespond(withServerError());
        var error = assertThrows(PasswordResetException.class,
                () -> sender.send(new Email("guardian@example.com"), "guardian"));
        assertNotNull(error.getCause());
        server.verify();
    }
}
