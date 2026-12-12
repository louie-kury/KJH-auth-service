package com.kjh.auth.config;

import com.kjh.auth.login.adapter.out.crypto.RsaJwtSigner;
import com.kjh.auth.login.adapter.out.crypto.RsaJwtVerifier;
import com.kjh.auth.login.application.port.in.JwtPublicKeys;
import com.nimbusds.jose.jwk.JWK;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.util.JSONObjectUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.converter.RsaKeyConverters;

import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.security.interfaces.RSAPrivateKey;
import java.text.ParseException;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "auth.login.jwt.enabled", havingValue = "true")
class LoginJwtConfig {
    @Bean
    RsaJwtSigner loginJwtSigner(
            @Value("${auth.login.jwt.issuer}") String issuer,
            @Value("${auth.login.jwt.audience}") String audience,
            @Value("${auth.login.jwt.active-kid}") String activeKid,
            @Value("${auth.login.jwt.private-key-pem:}") String privateKeyPem,
            @Value("${auth.login.jwt.public-jwks:}") String publicJwks) {
        return new RsaJwtSigner(issuerUri(issuer), audience, activeKid, loadPrivateKey(privateKeyPem),
                loadPublicKeys(publicJwks), Clock.systemUTC());
    }

    @Bean
    RsaJwtVerifier accessTokenVerifier(JwtPublicKeys keys, @Value("${auth.login.jwt.issuer}") String issuer,
            @Value("${auth.login.jwt.audience}") String audience) {
        return new RsaJwtVerifier(keys, issuer, audience, Clock.systemUTC());
    }

    private static URI issuerUri(String issuer) {
        try {
            return new URI(issuer);
        } catch (URISyntaxException exception) {
            throw new IllegalArgumentException("Login JWT issuer must be an HTTPS URL");
        }
    }

    private static RSAPrivateKey loadPrivateKey(String pem) {
        if (pem.isBlank()) {
            throw new IllegalArgumentException("Login JWT private key PEM is required");
        }
        try {
            return RsaKeyConverters.pkcs8().convert(
                    new ByteArrayInputStream(pem.getBytes(StandardCharsets.UTF_8)));
        } catch (RuntimeException exception) {
            throw new IllegalArgumentException("Cannot read login JWT RSA private key as PKCS#8 PEM");
        }
    }

    private static JWKSet loadPublicKeys(String contents) {
        if (contents.isBlank()) {
            throw new IllegalArgumentException("Login JWT public JWKS is required");
        }
        try {
            Map<String, Object> jwks = JSONObjectUtils.parse(contents);
            Map<String, Object>[] entries = JSONObjectUtils.getJSONObjectArray(jwks, "keys");
            if (entries == null) {
                throw new IllegalArgumentException("Missing JWKS keys array");
            }
            List<JWK> keys = new ArrayList<>();
            for (Map<String, Object> entry : entries) {
                keys.add(RSAKey.parse(entry));
            }
            return new JWKSet(keys);
        } catch (ParseException | RuntimeException exception) {
            throw new IllegalArgumentException("Cannot read login JWT public JWKS as JSON");
        }
    }
}
