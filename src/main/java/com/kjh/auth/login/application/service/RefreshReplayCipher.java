package com.kjh.auth.login.application.service;

import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import static java.nio.charset.StandardCharsets.UTF_8;

/**
 * Seals a refresh result under a key derived from the submitted (old) refresh token. Redis only holds that token's
 * hash, so only a request carrying the original token can open the stored result.
 */
final class RefreshReplayCipher {
    private static final String PURPOSE = "refresh-replay-v1:";
    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;
    private static final SecureRandom RANDOM = new SecureRandom();

    private RefreshReplayCipher() {
    }

    record Replay(String accessToken, String refreshToken, Instant accessTokenExpiresAt) {
    }

    static String seal(String oldRefreshToken, Replay replay) {
        try {
            byte[] iv = new byte[IV_BYTES];
            RANDOM.nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key(oldRefreshToken), new GCMParameterSpec(TAG_BITS, iv));
            String plain = replay.accessToken() + "\n" + replay.refreshToken() + "\n"
                    + replay.accessTokenExpiresAt().toEpochMilli();
            byte[] sealed = cipher.doFinal(plain.getBytes(UTF_8));
            byte[] out = Arrays.copyOf(iv, IV_BYTES + sealed.length);
            System.arraycopy(sealed, 0, out, IV_BYTES, sealed.length);
            return Base64.getEncoder().encodeToString(out);
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("Refresh replay encryption failed", exception);
        }
    }

    static Replay open(String oldRefreshToken, String sealed) {
        try {
            byte[] in = Base64.getDecoder().decode(sealed);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key(oldRefreshToken),
                    new GCMParameterSpec(TAG_BITS, in, 0, IV_BYTES));
            String[] parts = new String(cipher.doFinal(in, IV_BYTES, in.length - IV_BYTES), UTF_8).split("\n", -1);
            if (parts.length != 3) {
                throw new GeneralSecurityException("Malformed refresh replay");
            }
            return new Replay(parts[0], parts[1], Instant.ofEpochMilli(Long.parseLong(parts[2])));
        } catch (GeneralSecurityException | IllegalArgumentException exception) {
            throw new IllegalStateException("Refresh replay decryption failed", exception);
        }
    }

    private static SecretKeySpec key(String oldRefreshToken) throws GeneralSecurityException {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest((PURPOSE + oldRefreshToken).getBytes(UTF_8));
        return new SecretKeySpec(digest, "AES");
    }
}
