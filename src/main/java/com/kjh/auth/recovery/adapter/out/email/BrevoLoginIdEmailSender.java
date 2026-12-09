package com.kjh.auth.recovery.adapter.out.email;

import com.kjh.auth.account.domain.Email;
import com.kjh.auth.recovery.application.exception.LoginIdRecoveryException;
import com.kjh.auth.recovery.application.exception.LoginIdRecoveryException.Error;
import com.kjh.auth.recovery.application.port.out.LoginIdEmailSender;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

public final class BrevoLoginIdEmailSender implements LoginIdEmailSender {
    private final RestClient client;
    private final String from;
    private final String apiKey;

    public BrevoLoginIdEmailSender(RestClient client, String from, String apiKey) {
        this.client = client;
        this.from = new Email(from).value();
        if (apiKey == null || apiKey.isBlank()) {
            throw new IllegalArgumentException("Configure the Brevo API key");
        }
        this.apiKey = apiKey;
    }

    @Override
    public void send(Email email, String loginId) {
        String text = """
                요청하신 로그인 아이디는 %s입니다.

                본인이 요청하지 않았다면 이 메일을 무시해 주세요.
                """.formatted(loginId);
        try {
            var response = client.post().uri("/v3/smtp/email")
                    .header("api-key", apiKey).contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON)
                    .body(Map.of("sender", Map.of("email", from),
                            "to", List.of(Map.of("email", email.value())),
                            "subject", "로그인 아이디 안내", "textContent", text))
                    .retrieve().toEntity(SendResponse.class);
            SendResponse body = response.getBody();
            if (response.getStatusCode() != HttpStatus.CREATED || body == null
                    || body.messageId() == null || body.messageId().isBlank()) {
                throw new LoginIdRecoveryException(Error.SERVICE_UNAVAILABLE, 0);
            }
        } catch (RestClientException exception) {
            throw new LoginIdRecoveryException(Error.SERVICE_UNAVAILABLE, 0, exception);
        }
    }

    public record SendResponse(String messageId) {}
}
