package com.kjh.auth.login.adapter.out.crypto;

import com.kjh.auth.login.application.port.in.JwtPublicKeys;
import com.kjh.auth.login.application.port.out.AccessTokenIssuer;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.jwk.JWK;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.KeyOperation;
import com.nimbusds.jose.jwk.KeyUse;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtEncodingException;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

import java.net.URI;
import java.security.GeneralSecurityException;
import java.security.Signature;
import java.security.interfaces.RSAPrivateKey;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class RsaJwtSigner implements AccessTokenIssuer, JwtPublicKeys {
    private static final Logger LOGGER = LoggerFactory.getLogger(RsaJwtSigner.class);
    private static final Duration LIFETIME = Duration.ofMinutes(15 * 4 * 24);
    private static final int MINIMUM_RSA_BITS = 2_048;
    private final String issuer;
    private final String audience;
    private final Clock clock;
    private final JWKSet publicKeys;
    private final JwsHeader header;
    private final JwtEncoder encoder;

    public RsaJwtSigner(URI issuer, String audience, String activeKid, RSAPrivateKey privateKey,
            JWKSet publicKeys, Clock clock) {
        if (!"https".equalsIgnoreCase(issuer.getScheme()) || issuer.getHost() == null
                || issuer.getUserInfo() != null || issuer.getQuery() != null || issuer.getFragment() != null) {
            throw new IllegalArgumentException("Login JWT issuer must be an HTTPS URL");
        }
        if (audience.isBlank() || !audience.equals(audience.strip())
                || audience.codePoints().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException("Login JWT audience must be a nonblank identifier");
        }

        RSAKey activePublicKey = validateKeys(publicKeys, activeKid);
        validateKeyPair(activePublicKey, privateKey);
        RSAKey signingKey = new RSAKey.Builder(activePublicKey)
                .privateKey(privateKey)
                .keyUse(KeyUse.SIGNATURE)
                .keyOperations(Set.of(KeyOperation.SIGN))
                .algorithm(JWSAlgorithm.RS256)
                .build();

        this.issuer = issuer.toString();
        this.audience = audience;
        this.clock = clock;
        this.publicKeys = new JWKSet(publicKeys.getKeys());
        this.header = JwsHeader.with(SignatureAlgorithm.RS256).keyId(activeKid).build();
        this.encoder = new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(signingKey)));
    }

    @Override
    public IssuedAccessToken issue(UUID accountUuid, UUID sessionId) {
        Instant issuedAt = clock.instant();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(issuer)
                .audience(List.of(audience))
                .subject(accountUuid.toString())
                .claim("sid", sessionId.toString())
                .issuedAt(issuedAt)
                .expiresAt(issuedAt.plus(LIFETIME))
                .build();
        try {
            return new IssuedAccessToken(encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue(),
                    claims.getExpiresAt());
        } catch (JwtEncodingException exception) {
            LOGGER.warn("Login access token signing failed ({})", exception.getClass().getSimpleName());
            throw new UnavailableException(exception);
        }
    }

    @Override
    public Map<String, Object> publicJwks() {
        return publicKeys.toJSONObject(true);
    }

    private static RSAKey validateKeys(JWKSet publicKeys, String activeKid) {
        if (activeKid.isBlank()) {
            throw new IllegalArgumentException("Login JWT active key ID is required");
        }

        Set<String> keyIds = new HashSet<>();
        for (JWK key : publicKeys.getKeys()) {
            if (!(key instanceof RSAKey rsaKey) || key.isPrivate() || rsaKey.size() < MINIMUM_RSA_BITS
                    || (key.getKeyUse() != null && !KeyUse.SIGNATURE.equals(key.getKeyUse()))
                    || (key.getKeyOperations() != null && !key.getKeyOperations().equals(Set.of(KeyOperation.VERIFY)))
                    || (key.getAlgorithm() != null && !JWSAlgorithm.RS256.equals(key.getAlgorithm()))) {
                throw new IllegalArgumentException("Login JWKS must contain public RSA signing keys of at least 2048 bits");
            }
            if (key.getKeyID() == null || key.getKeyID().isBlank() || !keyIds.add(key.getKeyID())) {
                throw new IllegalArgumentException("Login JWKS key IDs must be nonblank and unique");
            }
            try {
                rsaKey.toRSAPublicKey();
            } catch (JOSEException exception) {
                throw new IllegalArgumentException("Login JWKS contains an invalid RSA public key");
            }
        }

        RSAKey activeKey = (RSAKey) publicKeys.getKeyByKeyId(activeKid);
        if (activeKey == null) {
            throw new IllegalArgumentException("Login JWKS does not contain the active signing key");
        }
        return activeKey;
    }

    private static void validateKeyPair(RSAKey publicKey, RSAPrivateKey privateKey) {
        try {
            Signature signature = Signature.getInstance("SHA256withRSA");
            byte[] challenge = publicKey.getModulus().decode();
            signature.initSign(privateKey);
            signature.update(challenge);
            byte[] signed = signature.sign();
            signature.initVerify(publicKey.toRSAPublicKey());
            signature.update(challenge);
            if (signature.verify(signed)) {
                return;
            }
        } catch (GeneralSecurityException | JOSEException exception) {
            throw new IllegalArgumentException("Login JWT key pair could not be validated");
        }
        throw new IllegalArgumentException("Login JWT private key does not match the active public key");
    }
}
