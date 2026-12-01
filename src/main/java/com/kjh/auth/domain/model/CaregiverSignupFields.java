package com.kjh.auth.domain.model;

import com.kjh.auth.domain.exception.InvalidBirthDateException;

import java.text.Normalizer;
import java.time.LocalDate;
import java.util.regex.Pattern;

public final class CaregiverSignupFields {
    private static final Pattern PHONE = Pattern.compile("010[0-9]{8}");
    private static final String WHITESPACE = "[\\p{javaWhitespace}\\p{Z}\\x{85}]";
    private static final Pattern ANY_WHITESPACE = Pattern.compile(WHITESPACE);
    private static final LocalDate MIN_BIRTH_DATE = LocalDate.of(1000, 1, 1);

    private CaregiverSignupFields() {
    }

    public static String name(String value) {
        String stripped = stripNameWhitespace(value);
        if (!hasLength(stripped, 2, 50) || ANY_WHITESPACE.matcher(stripped).find()) {
            throw new IllegalArgumentException("Invalid caregiver name");
        }
        return stripped;
    }

    private static String stripNameWhitespace(String value) {
        int start = 0;
        int end = value.length();
        while (start < end) {
            int codePoint = value.codePointAt(start);
            if (!isWhitespace(codePoint)) {
                break;
            }
            start += Character.charCount(codePoint);
        }
        while (start < end) {
            int codePoint = value.codePointBefore(end);
            if (!isWhitespace(codePoint)) {
                break;
            }
            end -= Character.charCount(codePoint);
        }
        return value.substring(start, end);
    }

    private static boolean isWhitespace(int codePoint) {
        return Character.isWhitespace(codePoint) || Character.isSpaceChar(codePoint) || codePoint == 0x85;
    }

    public static String phoneNumber(String value) {
        if (!PHONE.matcher(value).matches()) {
            throw new IllegalArgumentException("Invalid caregiver phone number");
        }
        return value;
    }

    public static LocalDate birthDate(LocalDate value) {
        if (value.isBefore(MIN_BIRTH_DATE)) {
            throw new InvalidBirthDateException();
        }
        return value;
    }

    public static LocalDate birthDate(LocalDate value, LocalDate today) {
        if (value.isAfter(today)) {
            throw new InvalidBirthDateException();
        }
        return birthDate(value);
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
