package com.kjh.auth.account.domain;

import com.kjh.auth.account.domain.exception.InvalidNicknameException;

import java.util.regex.Pattern;

public record Nickname(String value) {
    private static final Pattern FORMAT = Pattern.compile("[가-힣A-Za-z0-9]{2,10}");

    public Nickname {
        if (value == null || !FORMAT.matcher(value).matches()) {
            throw new InvalidNicknameException();
        }
    }
}
