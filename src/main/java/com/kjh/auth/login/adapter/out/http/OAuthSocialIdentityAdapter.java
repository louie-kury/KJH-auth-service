package com.kjh.auth.login.adapter.out.http;

import com.kjh.auth.login.application.port.out.SocialIdentityPort;
import com.kjh.auth.login.domain.SocialProvider;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.util.Map;
import java.util.Optional;

/**
 * Verifies next-auth provider access tokens. Each token's audience is checked so a token issued to another
 * application cannot sign in here.
 */
public final class OAuthSocialIdentityAdapter implements SocialIdentityPort {
    private static final Logger LOGGER = LoggerFactory.getLogger(OAuthSocialIdentityAdapter.class);
    private static final ParameterizedTypeReference<Map<String, Object>> JSON = new ParameterizedTypeReference<>() {
    };

    private final RestClient kakao;
    private final RestClient google;
    private final String kakaoAppId;
    private final String googleClientId;

    public OAuthSocialIdentityAdapter(RestClient kakao, RestClient google, String kakaoAppId, String googleClientId) {
        this.kakao = kakao;
        this.google = google;
        this.kakaoAppId = kakaoAppId;
        this.googleClientId = googleClientId;
    }

    @Override
    public Optional<SocialIdentity> verify(SocialProvider provider, String accessToken) {
        try {
            return switch (provider) {
                case KAKAO -> verifyKakao(accessToken);
                case GOOGLE -> verifyGoogle(accessToken);
            };
        } catch (RestClientResponseException exception) {
            int status = exception.getStatusCode().value();
            if (status == 400 || status == 401) {
                return Optional.empty();
            }
            throw unavailable(provider, exception);
        } catch (RestClientException exception) {
            throw unavailable(provider, exception);
        }
    }

    private Optional<SocialIdentity> verifyKakao(String accessToken) {
        if (kakaoAppId.isEmpty()) {
            throw new UnavailableException(new IllegalStateException("Kakao app id is not configured"));
        }
        Map<String, Object> tokenInfo = kakao.get().uri("/v1/user/access_token_info")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken).retrieve().body(JSON);
        if (tokenInfo == null || !kakaoAppId.equals(text(tokenInfo.get("app_id")))) {
            return Optional.empty();
        }
        Map<String, Object> user = kakao.get().uri("/v2/user/me")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken).retrieve().body(JSON);
        String id = user == null ? null : text(user.get("id"));
        if (id == null || !id.equals(text(tokenInfo.get("id")))) {
            return Optional.empty();
        }
        String email = null;
        if (user.get("kakao_account") instanceof Map<?, ?> account
                && Boolean.TRUE.equals(account.get("is_email_valid"))
                && Boolean.TRUE.equals(account.get("is_email_verified"))) {
            email = text(account.get("email"));
        }
        return Optional.of(new SocialIdentity(SocialProvider.KAKAO, id, email));
    }

    private Optional<SocialIdentity> verifyGoogle(String accessToken) {
        if (googleClientId.isEmpty()) {
            throw new UnavailableException(new IllegalStateException("Google client id is not configured"));
        }
        Map<String, Object> tokenInfo = google.get()
                .uri(uri -> uri.path("/tokeninfo").queryParam("access_token", "{token}").build(accessToken))
                .retrieve().body(JSON);
        String id = tokenInfo == null ? null : text(tokenInfo.get("sub"));
        if (id == null || !googleClientId.equals(text(tokenInfo.get("aud")))) {
            return Optional.empty();
        }
        // tokeninfo returns email_verified as the string "true".
        String email = "true".equals(text(tokenInfo.get("email_verified"))) ? text(tokenInfo.get("email")) : null;
        return Optional.of(new SocialIdentity(SocialProvider.GOOGLE, id, email));
    }

    private static String text(Object value) {
        if (value instanceof String string) {
            return string.isBlank() ? null : string;
        }
        if (value instanceof Number || value instanceof Boolean) {
            return value.toString();
        }
        return null;
    }

    private static UnavailableException unavailable(SocialProvider provider, RestClientException exception) {
        LOGGER.warn("{} token verification failed ({})", provider, exception.getClass().getSimpleName());
        return new UnavailableException(exception);
    }
}
