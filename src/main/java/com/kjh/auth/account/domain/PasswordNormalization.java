package com.kjh.auth.account.domain;

import java.text.Normalizer;

public final class PasswordNormalization {
    private PasswordNormalization() {
    }

    public static String normalize(String value) {
        return Normalizer.normalize(value, Normalizer.Form.NFC);
    }
}
