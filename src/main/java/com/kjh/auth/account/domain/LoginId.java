package com.kjh.auth.account.domain;

import com.kjh.auth.account.domain.exception.InvalidLoginIdException;

import java.util.regex.Pattern;

public record LoginId(String value) {
    private static final Pattern FORMAT = Pattern.compile("[A-Za-z0-9]{4,20}");

    public LoginId {
        if (value == null || !FORMAT.matcher(value).matches()) {
            throw new InvalidLoginIdException();
        }
    }
}
