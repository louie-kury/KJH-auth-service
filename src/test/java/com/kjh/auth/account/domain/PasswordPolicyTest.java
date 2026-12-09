package com.kjh.auth.account.domain;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class PasswordPolicyTest {
    @Test
    void boundsCountUnicodeCodePointsAndPreserveSpacesAndCase() {
        assertEquals("A".repeat(15), PasswordPolicy.validate("A".repeat(15)));
        assertEquals("🐶".repeat(64), PasswordPolicy.validate("🐶".repeat(64)));
        assertEquals(" Valid password ", PasswordPolicy.validate(" Valid password "));
        assertThrows(IllegalArgumentException.class, () -> PasswordPolicy.validate("a".repeat(14)));
        assertThrows(IllegalArgumentException.class, () -> PasswordPolicy.validate("🐶".repeat(65)));
        assertTrue(PasswordPolicy.matchesLoginId("GUARDIAN12345678", new LoginId("guardian12345678")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"               ",
            "\u00a0\u00a0\u00a0\u00a0\u00a0\u00a0\u00a0\u00a0\u00a0\u00a0\u00a0\u00a0\u00a0\u00a0\u00a0",
            "valid-password\n", "valid-password\u0000", "valid-password\ud800"})
    void rejectsWhitespaceOnlyControlsAndUnpairedSurrogate(String password) {
        assertThrows(IllegalArgumentException.class, () -> PasswordPolicy.validate(password));
    }
}
