package com.kjh.auth.login.adapter.out.crypto;

import static org.junit.jupiter.api.Assertions.*;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.crypto.RSASSAVerifier;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.SignedJWT;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class RsaJwtSessionTest {
    @Test
    void signsAccountAndSessionAndReportsActualExpiration() throws Exception {
        var key = new RSAKeyGenerator(2048).keyID("test-key").generate();
        Instant now = Instant.parse("2026-12-09T00:00:00Z");
        var signer = new RsaJwtSigner(URI.create("https://auth.example.test"), "test-audience", "test-key",
                key.toRSAPrivateKey(), new JWKSet(key.toPublicJWK()), Clock.fixed(now, ZoneOffset.UTC));
        UUID account = UUID.randomUUID();
        UUID session = UUID.randomUUID();
        var issued = signer.issue(account, session);
        var jwt = SignedJWT.parse(issued.value());
        assertTrue(jwt.verify(new RSASSAVerifier(key.toRSAPublicKey())));
        assertEquals(JWSAlgorithm.RS256, jwt.getHeader().getAlgorithm());
        assertEquals(account.toString(), jwt.getJWTClaimsSet().getSubject());
        assertEquals(session.toString(), jwt.getJWTClaimsSet().getStringClaim("sid"));
        assertEquals("https://auth.example.test", jwt.getJWTClaimsSet().getIssuer());
        assertTrue(jwt.getJWTClaimsSet().getAudience().contains("test-audience"));
        assertEquals(now.plus(Duration.ofHours(24)), issued.expiresAt());
        assertEquals(issued.expiresAt(), jwt.getJWTClaimsSet().getExpirationTime().toInstant());
        assertFalse(issued.toString().contains(issued.value()));
    }
}
