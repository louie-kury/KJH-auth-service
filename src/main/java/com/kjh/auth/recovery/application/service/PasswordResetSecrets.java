package com.kjh.auth.recovery.application.service;

import com.kjh.auth.account.domain.Email;
import com.kjh.auth.account.domain.LoginId;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

public final class PasswordResetSecrets {
    private final SecureRandom random = new SecureRandom();
    private final SecretKeySpec key;

    public PasswordResetSecrets(String encodedKey) {
        try {
            byte[] bytes = Base64.getDecoder().decode(encodedKey);
            if (bytes.length < 32) {
                throw new IllegalArgumentException();
            }
            key = new SecretKeySpec(bytes, "HmacSHA256");
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("Configure a Base64 email code HMAC key with 32 or more bytes");
        }
    }

    public String newCode() {
        return String.format(Locale.ROOT, "%06d", random.nextInt(1_000_000));
    }

    public String newToken() {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    public static String tokenDigest(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(token.getBytes(StandardCharsets.US_ASCII)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("Cannot hash password reset token", exception);
        }
    }

    public static boolean isToken(String token) {
        if (token == null || !token.matches("[A-Za-z0-9_-]{43}")) {
            return false;
        }
        return Base64.getUrlEncoder().withoutPadding()
                .encodeToString(Base64.getUrlDecoder().decode(token)).equals(token);
    }

    public String codeDigest(UUID accountId, LoginId loginId, Email email, String code) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(key);
            String value = "password-reset\n" + accountId + "\n" + loginId.value().toLowerCase(Locale.ROOT)
                    + "\n" + email.value() + "\n" + code;
            return HexFormat.of().formatHex(mac.doFinal(value.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("Cannot hash password reset code", exception);
        }
    }
}
