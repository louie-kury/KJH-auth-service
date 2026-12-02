package com.kjh.auth.config;

import com.kjh.auth.login.adapter.out.crypto.RsaJwtSigner;
import com.nimbusds.jose.jwk.JWK;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.util.JSONObjectUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.converter.RsaKeyConverters;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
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
            @Value("${auth.login.jwt.private-key-file}") String privateKeyFile,
            @Value("${auth.login.jwt.public-jwks-file}") String publicJwksFile) {
        return new RsaJwtSigner(issuerUri(issuer), audience, activeKid, loadPrivateKey(privateKeyFile),
                loadPublicKeys(publicJwksFile), Clock.systemUTC());
    }

    private static URI issuerUri(String issuer) {
        try {
            return new URI(issuer);
        } catch (URISyntaxException exception) {
            throw new IllegalArgumentException("Login JWT issuer must be an HTTPS URL");
        }
    }

    private static RSAPrivateKey loadPrivateKey(String location) {
        if (location.isBlank()) {
            throw new IllegalArgumentException("Login JWT private key file is required");
        }
        try (InputStream input = Files.newInputStream(Path.of(location))) {
            return RsaKeyConverters.pkcs8().convert(input);
        } catch (IOException | RuntimeException exception) {
            throw new IllegalArgumentException("Cannot read login JWT RSA private key as PKCS#8 PEM");
        }
    }

    private static JWKSet loadPublicKeys(String location) {
        if (location.isBlank()) {
            throw new IllegalArgumentException("Login JWT public JWKS file is required");
        }
        try {
            Map<String, Object> jwks = JSONObjectUtils.parse(Files.readString(Path.of(location)));
            Map<String, Object>[] entries = JSONObjectUtils.getJSONObjectArray(jwks, "keys");
            if (entries == null) {
                throw new IllegalArgumentException("Missing JWKS keys array");
            }
            List<JWK> keys = new ArrayList<>();
            for (Map<String, Object> entry : entries) {
                keys.add(RSAKey.parse(entry));
            }
            return new JWKSet(keys);
        } catch (IOException | ParseException | RuntimeException exception) {
            throw new IllegalArgumentException("Cannot read login JWT public JWKS as JSON");
        }
    }
}
