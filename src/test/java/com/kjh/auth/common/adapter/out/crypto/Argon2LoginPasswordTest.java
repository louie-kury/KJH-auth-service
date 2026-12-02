package com.kjh.auth.common.adapter.out.crypto;

import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;

import static org.assertj.core.api.Assertions.assertThat;

class Argon2LoginPasswordTest {
    private final Argon2PasswordHashAdapter passwords = new Argon2PasswordHashAdapter();

    @Test
    void verifiesSignupHashWhilePreservingCaseAndSurroundingSpaces() {
        String password = " A test passphrase! ";
        String signupHash = new Argon2PasswordEncoder(16, 32, 1, 19_456, 2).encode(password);

        assertThat(passwords.matches(password, signupHash)).isTrue();
        assertThat(passwords.matches(" a test passphrase! ", signupHash)).isFalse();
        assertThat(passwords.matches(password.strip(), signupHash)).isFalse();
        assertThat(passwords.matches(password, null)).isFalse();
        assertThat(passwords.needsRehash(signupHash)).isFalse();
    }

    @Test
    void marksAnAcceptedOlderHashForUpgrade() {
        String password = "An older test passphrase!";
        String olderHash = new Argon2PasswordEncoder(16, 32, 1, 8_192, 1).encode(password);

        assertThat(passwords.matches(password, olderHash)).isTrue();
        assertThat(passwords.needsRehash(olderHash)).isTrue();
        assertThat(passwords.needsRehash(passwords.hash(password))).isFalse();
    }
}
