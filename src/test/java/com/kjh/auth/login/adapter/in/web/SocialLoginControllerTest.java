package com.kjh.auth.login.adapter.in.web;

import static org.junit.jupiter.api.Assertions.*;

import com.kjh.auth.account.domain.Nickname;
import com.kjh.auth.common.adapter.in.web.ValidationException;
import com.kjh.auth.login.domain.SocialProvider;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class SocialLoginControllerTest {
    @Test
    void acceptsNextAuthProviderIdsAndOptionalProfileFields() {
        var command = SocialLoginController.toCommand(Map.of("provider", "google", "providerAccessToken", "ya29.token"));
        assertEquals(SocialProvider.GOOGLE, command.provider());
        assertNull(command.providerAccountId());
        assertFalse(command.toString().contains("ya29"));
    }

    @Test
    void rejectsUnsupportedProviderAndMalformedToken() {
        assertThrows(ValidationException.class, () -> SocialLoginController.toCommand(
                Map.of("provider", "naver", "providerAccessToken", "token")));
        assertThrows(ValidationException.class, () -> SocialLoginController.toCommand(
                Map.of("provider", "kakao", "providerAccessToken", "token with space")));
        var numericId = new HashMap<String, Object>(Map.of("provider", "kakao", "providerAccessToken", "token"));
        numericId.put("providerAccountId", 42);
        assertThrows(ValidationException.class, () -> SocialLoginController.toCommand(numericId));
    }

    @Test
    void randomNicknameFollowsNicknameRule() {
        for (int i = 0; i < 100; i++) {
            assertEquals(10, Nickname.random().value().length());
        }
    }
}
