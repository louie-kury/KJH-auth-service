package com.kjh.auth.login.adapter.out.crypto;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.crypto.RSASSAVerifier;
import com.nimbusds.jose.jwk.JWK;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jwt.SignedJWT;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class RsaJwtSignerTest {
    private static final URI ISSUER = URI.create("https://auth.example.test");
    private static final String AUDIENCE = "gateway-test";
    private static final Instant NOW = Instant.parse("2026-11-29T00:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static KeyPair active;
    private static KeyPair previous;

    @BeforeAll
    static void generateTestKeys() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        active = generator.generateKeyPair();
        previous = generator.generateKeyPair();
    }

    @Test
    void signsRs256TokenWithTheActivePublicKeyIdAndApprovedClaims() throws Exception {
        var activeJwk = publicKey(active, "current");
        JWKSet keySet = new JWKSet(List.of(publicKey(previous, "previous"), activeJwk));
        RsaJwtSigner signer = new RsaJwtSigner(ISSUER, AUDIENCE, "current", (RSAPrivateKey) active.getPrivate(),
                keySet, CLOCK);
        UUID account = UUID.fromString("12c23385-4df6-4beb-bef5-3985e245f4e4");

        SignedJWT signed = SignedJWT.parse(signer.issue(account));
        assertThat(signed.getHeader().getAlgorithm()).isEqualTo(JWSAlgorithm.RS256);
        assertThat(signed.getHeader().getKeyID()).isEqualTo("current");

        JWKSet published = JWKSet.parse(signer.publicJwks());
        assertThat(published.getKeys()).extracting(JWK::getKeyID).containsExactlyInAnyOrder("current", "previous");
        assertThat(published.getKeys()).noneMatch(JWK::isPrivate);
        RSAKey verificationKey = (RSAKey) published.getKeyByKeyId(signed.getHeader().getKeyID());
        assertThat(signed.verify(new RSASSAVerifier(verificationKey))).isTrue();

        var claims = signed.getJWTClaimsSet();
        assertThat(claims.getIssuer()).isEqualTo(ISSUER.toString());
        assertThat(claims.getAudience()).containsExactly(AUDIENCE);
        assertThat(claims.getSubject()).isEqualTo(account.toString());
        assertThat(claims.getIssueTime().toInstant()).isEqualTo(NOW);
        assertThat(claims.getExpirationTime().toInstant()).isEqualTo(Instant.parse("2026-11-29T00:15:00Z"));
    }

    @Test
    void rejectsPrivateJwkAndMismatchedActiveKey() {
        RSAPrivateKey activePrivate = (RSAPrivateKey) active.getPrivate();
        RSAKey privateJwk = new RSAKey.Builder(publicKey(active, "current")).privateKey(activePrivate).build();

        assertThatIllegalArgumentException().isThrownBy(() -> new RsaJwtSigner(ISSUER, AUDIENCE, "current",
                activePrivate, new JWKSet(privateJwk), CLOCK));
        assertThatIllegalArgumentException().isThrownBy(() -> new RsaJwtSigner(ISSUER, AUDIENCE, "current",
                activePrivate, new JWKSet(publicKey(previous, "current")), CLOCK));
    }

    private static RSAKey publicKey(KeyPair pair, String kid) {
        return new RSAKey.Builder((RSAPublicKey) pair.getPublic()).keyID(kid).build();
    }
}
