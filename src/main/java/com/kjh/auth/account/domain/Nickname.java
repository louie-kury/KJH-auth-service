package com.kjh.auth.account.domain;

import com.kjh.auth.account.domain.exception.InvalidNicknameException;

import java.security.SecureRandom;
import java.util.regex.Pattern;

public record Nickname(String value) {
    private static final Pattern FORMAT = Pattern.compile("[가-힣A-Za-z0-9]{2,10}");
    private static final String RANDOM_ALPHABET = "abcdefghijklmnopqrstuvwxyz0123456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    public Nickname {
        if (value == null || !FORMAT.matcher(value).matches()) {
            throw new InvalidNicknameException();
        }
    }

    /** Social signup nickname: "회원" plus 8 random characters, changeable later in Member. */
    public static Nickname random() {
        var value = new StringBuilder("회원");
        for (int i = 0; i < 8; i++) {
            value.append(RANDOM_ALPHABET.charAt(RANDOM.nextInt(RANDOM_ALPHABET.length())));
        }
        return new Nickname(value.toString());
    }
}
