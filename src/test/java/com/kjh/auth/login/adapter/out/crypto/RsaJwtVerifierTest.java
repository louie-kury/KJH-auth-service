package com.kjh.auth.login.adapter.out.crypto;

import static org.junit.jupiter.api.Assertions.*;

import com.kjh.auth.login.application.port.out.AccessTokenVerifier.InvalidAccessTokenException;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.UUID;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class RsaJwtVerifierTest {
    private static RSAKey key;
    private static final Instant NOW = Instant.parse("2026-12-09T10:00:00Z");
    private final UUID account = UUID.randomUUID();
    private final UUID session = UUID.randomUUID();

    @BeforeAll
    static void keys() throws Exception {
        key = new RSAKeyGenerator(2048).keyID("test-key").generate();
    }

    @Test
    void acceptsOnlyVerifiedSubjectAndSession() throws Exception {
        var result = adapter().verify(sign(claims().build(), key));
        assertEquals(account, result.accountId());
        assertEquals(session, result.sessionId());
        assertEquals(NOW.minusSeconds(1), result.issuedAt());
        assertEquals(NOW.plusSeconds(60), result.expiresAt());
    }

    @Test
    void rejectsExpiredWrongIssuerAudienceMissingAndMalformedIdentity() throws Exception {
        for (var claims : new JWTClaimsSet[]{
                claims().expirationTime(Date.from(NOW)).build(), claims().issuer("https://other.example").build(),
                claims().audience("other").build(), claims().claim("sid", null).build(),
                claims().subject("1-1-1-1-1").build(), claims().issueTime(Date.from(NOW.plusSeconds(1))).build(),
                claims().notBeforeTime(Date.from(NOW.plusSeconds(1))).build()}) {
            String token = sign(claims, key);
            assertThrows(InvalidAccessTokenException.class, () -> adapter().verify(token));
        }
    }

    @Test
    void rejectsForgedSignatureMissingTokenAndUnknownKey() throws Exception {
        var other = new RSAKeyGenerator(2048).keyID("test-key").generate();
        String forged = sign(claims().build(), other);
        String unknown = sign(claims().build(), new RSAKeyGenerator(2048).keyID("other-key").generate());
        for (String token : new String[]{forged, unknown, "invalid", null, "a".repeat(8193)}) {
            assertThrows(InvalidAccessTokenException.class, () -> adapter().verify(token));
        }
    }

    private JWTClaimsSet.Builder claims() {
        return new JWTClaimsSet.Builder().issuer("https://auth.example").audience("test-api")
                .subject(account.toString()).claim("sid", session.toString())
                .issueTime(Date.from(NOW.minusSeconds(1))).expirationTime(Date.from(NOW.plusSeconds(60)));
    }

    private RsaJwtVerifier adapter() {
        return new RsaJwtVerifier(() -> new JWKSet(key.toPublicJWK()).toJSONObject(),
                "https://auth.example", "test-api", Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private static String sign(JWTClaimsSet claims, RSAKey signingKey) throws Exception {
        var jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256)
                .type(JOSEObjectType.JWT).keyID(signingKey.getKeyID()).build(), claims);
        jwt.sign(new RSASSASigner(signingKey));
        return jwt.serialize();
    }
}
