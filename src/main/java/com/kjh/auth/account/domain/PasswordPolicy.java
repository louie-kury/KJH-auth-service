package com.kjh.auth.account.domain;

import java.util.regex.Pattern;

public final class PasswordPolicy {
    private static final Pattern WHITESPACE = Pattern.compile("[\\p{javaWhitespace}\\p{Z}\\x{85}]");

    private PasswordPolicy() {
    }

    public static boolean matchesLoginId(String normalizedPassword, LoginId loginId) {
        return loginId != null && normalizedPassword.equalsIgnoreCase(loginId.value());
    }

    public static String validate(String normalizedPassword) {
        int length = normalizedPassword.codePointCount(0, normalizedPassword.length());
        if (length < 15 || length > 64 || normalizedPassword.codePoints().anyMatch(PasswordPolicy::invalidCodePoint)
                || WHITESPACE.matcher(normalizedPassword).replaceAll("").isEmpty()) {
            throw new IllegalArgumentException("Invalid caregiver password");
        }
        return normalizedPassword;
    }

    private static boolean invalidCodePoint(int codePoint) {
        return Character.isISOControl(codePoint)
                || (codePoint >= Character.MIN_SURROGATE && codePoint <= Character.MAX_SURROGATE);
    }
}
