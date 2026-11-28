package com.kjh.auth.adapter.out.crypto;

import com.kjh.auth.application.port.out.PasswordHashPort;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;

public final class Argon2PasswordHashAdapter implements PasswordHashPort {
    private final Argon2PasswordEncoder encoder = new Argon2PasswordEncoder(16, 32, 1, 19_456, 2);

    @Override
    public String hash(String password) {
        return encoder.encode(password);
    }
}
