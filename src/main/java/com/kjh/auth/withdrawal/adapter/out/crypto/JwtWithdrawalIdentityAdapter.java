package com.kjh.auth.withdrawal.adapter.out.crypto;

import com.kjh.auth.login.application.port.in.JwtPublicKeys;
import com.kjh.auth.withdrawal.application.exception.WithdrawalException;
import com.kjh.auth.withdrawal.application.exception.WithdrawalException.Error;
import com.kjh.auth.withdrawal.application.port.out.WithdrawalIdentityPort;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.crypto.RSASSAVerifier;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jwt.SignedJWT;
import java.text.ParseException;
import java.time.Clock;
import java.util.UUID;

public final class JwtWithdrawalIdentityAdapter implements WithdrawalIdentityPort {
    private final JWKSet keys;
    private final String issuer;
    private final String audience;
    private final Clock clock;

    public JwtWithdrawalIdentityAdapter(JwtPublicKeys keys, String issuer, String audience, Clock clock) {
        try {
            this.keys = JWKSet.parse(keys.publicJwks());
        } catch (ParseException exception) {
            throw new IllegalArgumentException("Cannot read withdrawal verification keys", exception);
        }
        this.issuer = issuer;
        this.audience = audience;
        this.clock = clock;
    }

    @Override
    public Identity authenticate(String accessToken) {
        try {
            if (accessToken == null || accessToken.length() > 8192) {
                throw new WithdrawalException(Error.AUTHENTICATION_REQUIRED);
            }
            var jwt = SignedJWT.parse(accessToken);
            var header = jwt.getHeader();
            var key = keys.getKeyByKeyId(header.getKeyID());
            if (!JWSAlgorithm.RS256.equals(header.getAlgorithm()) || header.getKeyID() == null
                    || header.getCriticalParams() != null || !(key instanceof RSAKey rsa)
                    || !jwt.verify(new RSASSAVerifier(rsa.toRSAPublicKey()))) {
                throw new WithdrawalException(Error.AUTHENTICATION_REQUIRED);
            }
            var claims = jwt.getJWTClaimsSet();
            var now = clock.instant();
            if (!issuer.equals(claims.getIssuer()) || !claims.getAudience().contains(audience)
                    || claims.getExpirationTime() == null || !claims.getExpirationTime().toInstant().isAfter(now)
                    || claims.getIssueTime() == null || claims.getIssueTime().toInstant().isAfter(now)
                    || (claims.getNotBeforeTime() != null && claims.getNotBeforeTime().toInstant().isAfter(now))) {
                throw new WithdrawalException(Error.AUTHENTICATION_REQUIRED);
            }
            return new Identity(uuid(claims.getSubject()), uuid(claims.getStringClaim("sid")),
                    claims.getIssueTime().toInstant());
        } catch (ParseException | JOSEException | IllegalArgumentException exception) {
            throw new WithdrawalException(Error.AUTHENTICATION_REQUIRED);
        }
    }

    private static UUID uuid(String value) {
        if (value == null || !value.matches("[0-9a-fA-F]{8}(-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}")) {
            throw new IllegalArgumentException("Invalid identity");
        }
        return UUID.fromString(value);
    }
}
