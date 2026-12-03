package com.kjh.auth.common.adapter.out.crypto;

import com.kjh.auth.login.application.port.out.LoginPasswordVerifier;
import com.kjh.auth.common.application.port.out.PasswordHashPort;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;

import java.util.Base64;
import java.util.regex.Pattern;

public final class Argon2PasswordHashAdapter implements PasswordHashPort, LoginPasswordVerifier {
    private static final int SALT_BYTES = 16;
    private static final int HASH_BYTES = 32;
    private static final int PARALLELISM = 1;
    private static final int MEMORY_KIB = 19_456;
    private static final int ITERATIONS = 2;
    private static final String POLICY_PREFIX = "$argon2id$v=19$m=" + MEMORY_KIB
            + ",t=" + ITERATIONS + ",p=" + PARALLELISM + "$";
    private static final Base64.Encoder UNPADDED_BASE64 = Base64.getEncoder().withoutPadding();
    private static final String DUMMY_SALT = UNPADDED_BASE64.encodeToString(new byte[SALT_BYTES]);
    private static final String DUMMY_DIGEST = UNPADDED_BASE64.encodeToString(new byte[HASH_BYTES]);
    private static final Pattern CURRENT_ENCODING = Pattern.compile(
            Pattern.quote(POLICY_PREFIX) + "[A-Za-z0-9+/]{" + DUMMY_SALT.length()
                    + "}\\$[A-Za-z0-9+/]{" + DUMMY_DIGEST.length() + "}");
    // A synthetic PHC value with the current work factors, a 16-byte salt and a 32-byte digest.
    private static final String DUMMY_HASH = POLICY_PREFIX + DUMMY_SALT + "$" + DUMMY_DIGEST;

    private final Argon2PasswordEncoder encoder = new Argon2PasswordEncoder(
            SALT_BYTES, HASH_BYTES, PARALLELISM, MEMORY_KIB, ITERATIONS);

    @Override
    public String hash(String password) {
        return encoder.encode(password);
    }

    @Override
    public boolean matches(String normalizedPassword, String storedHash) {
        String hash = storedHash == null ? DUMMY_HASH : storedHash;
        boolean matched = encoder.matches(normalizedPassword, hash);
        return storedHash != null && matched;
    }

    @Override
    public boolean needsRehash(String storedHash) {
        return !CURRENT_ENCODING.matcher(storedHash).matches();
    }
}
