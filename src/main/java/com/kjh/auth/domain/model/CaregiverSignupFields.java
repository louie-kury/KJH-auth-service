package com.kjh.auth.domain.model;

import java.text.Normalizer;
import java.time.LocalDate;
import java.util.regex.Pattern;

public final class CaregiverSignupFields {
    private static final Pattern PHONE = Pattern.compile("010[0-9]{8}");
    private static final String WHITESPACE = "[\\p{javaWhitespace}\\p{Z}\\x{85}]";
    private static final Pattern ANY_WHITESPACE = Pattern.compile(WHITESPACE);
    private static final Pattern EDGE_WHITESPACE = Pattern.compile("^" + WHITESPACE + "+|" + WHITESPACE + "+$");
    private static final LocalDate MIN_BIRTH_DATE = LocalDate.of(1000, 1, 1);

    private CaregiverSignupFields() {
    }

    public static String name(String value) {
        String stripped = EDGE_WHITESPACE.matcher(value).replaceAll("");
        if (!hasLength(stripped, 2, 50) || ANY_WHITESPACE.matcher(stripped).find()) {
            throw new IllegalArgumentException("Invalid caregiver name");
        }
        return stripped;
    }

    public static String phoneNumber(String value) {
        if (!PHONE.matcher(value).matches()) {
            throw new IllegalArgumentException("Invalid caregiver phone number");
        }
        return value;
    }

    public static LocalDate birthDate(LocalDate value) {
        if (value.isBefore(MIN_BIRTH_DATE)) {
            throw new IllegalArgumentException("Invalid caregiver birth date");
        }
        return value;
    }

    public static String address(String value) {
        if (!hasLength(value, 1, 255) || ANY_WHITESPACE.matcher(value).replaceAll("").isEmpty()) {
            throw new IllegalArgumentException("Invalid caregiver address");
        }
        return value;
    }

    public static String normalizePassword(String value) {
        return Normalizer.normalize(value, Normalizer.Form.NFC);
    }

    public static boolean passwordMatchesLoginId(String normalizedPassword, LoginId loginId) {
        return loginId != null && normalizedPassword.equalsIgnoreCase(loginId.value());
    }

    public static String validatePassword(String normalizedPassword) {
        if (!hasLength(normalizedPassword, 15, 64)
                || normalizedPassword.codePoints().anyMatch(CaregiverSignupFields::invalidPasswordCodePoint)
                || ANY_WHITESPACE.matcher(normalizedPassword).replaceAll("").isEmpty()) {
            throw new IllegalArgumentException("Invalid caregiver password");
        }
        return normalizedPassword;
    }

    private static boolean invalidPasswordCodePoint(int codePoint) {
        return Character.isISOControl(codePoint)
                || (codePoint >= Character.MIN_SURROGATE && codePoint <= Character.MAX_SURROGATE);
    }

    private static boolean hasLength(String value, int min, int max) {
        int length = value.codePointCount(0, value.length());
        return length >= min && length <= max;
    }
}
