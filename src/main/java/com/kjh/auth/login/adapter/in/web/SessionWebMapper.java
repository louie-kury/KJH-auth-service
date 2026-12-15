package com.kjh.auth.login.adapter.in.web;

import com.kjh.auth.common.adapter.in.web.ValidationException;
import com.kjh.auth.common.adapter.in.web.dto.FieldError;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;

final class SessionWebMapper {
    private SessionWebMapper() {
    }

    static String refreshToken(Map<String, Object> body) {
        return opaqueToken(body, "refreshToken", "Refresh Token");
    }

    static String sessionId(Map<String, Object> body) {
        return opaqueToken(body, "sessionId", "세션 ID");
    }

    private static String opaqueToken(Map<String, Object> body, String field, String label) {
        Object input = body.get(field);
        if (input instanceof String token && token.matches("[A-Za-z0-9_-]{43}")) {
            byte[] decoded = Base64.getUrlDecoder().decode(token);
            if (Base64.getUrlEncoder().withoutPadding().encodeToString(decoded).equals(token)) {
                return token;
            }
        }
        throw invalid(field, label + "은 43자 Base64URL 문자열이어야 합니다.");
    }

    static UUID uuid(Map<String, Object> body, String field) {
        return uuid(body.get(field), field);
    }

    static UUID uuid(Object input, String field) {
        if (input instanceof String value) {
            try {
                UUID uuid = UUID.fromString(value);
                if (uuid.toString().equalsIgnoreCase(value)) {
                    return uuid;
                }
            } catch (IllegalArgumentException ignored) {
                // UUID parsing errors use the same field validation response as missing values.
            }
        }
        throw invalid(field, "올바른 UUID 문자열을 입력해 주세요.");
    }

    private static ValidationException invalid(String field, String message) {
        return new ValidationException(List.of(new FieldError(field, message)));
    }
}
