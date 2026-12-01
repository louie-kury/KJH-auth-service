package com.kjh.auth.application.service.command;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import java.util.regex.Pattern;

final class SignupEmailProofToken {
    private static final Pattern FORMAT = Pattern.compile("[A-Za-z0-9_-]{43}");

    private SignupEmailProofToken() {
    }

    static boolean isWellFormed(String token) {
        if (token == null || !FORMAT.matcher(token).matches()) {
            return false;
        }
        return Base64.getUrlEncoder().withoutPadding()
                .encodeToString(Base64.getUrlDecoder().decode(token)).equals(token);
    }

    static byte[] digest(String token) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.US_ASCII));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("Cannot hash signup email proof", exception);
        }
    }
}
