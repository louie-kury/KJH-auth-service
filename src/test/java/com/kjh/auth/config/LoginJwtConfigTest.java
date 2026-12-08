package com.kjh.auth.config;

import com.kjh.auth.login.adapter.in.web.JwksController;
import com.kjh.auth.login.adapter.out.crypto.RsaJwtSigner;
import com.kjh.auth.login.application.port.in.JwtPublicKeys;
import com.nimbusds.jose.crypto.RSASSAVerifier;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jwt.SignedJWT;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.util.Base64;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class LoginJwtConfigTest {
    private static KeyPair testKey;

    @BeforeAll
    static void generateTestKey() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        testKey = generator.generateKeyPair();
    }

    @Test
    void disabledJwtDoesNotRequireKeyContents() {
        new ApplicationContextRunner().withUserConfiguration(LoginJwtConfig.class)
                .withPropertyValues("auth.login.jwt.enabled=false")
                .run(context -> assertThat(context).hasNotFailed().doesNotHaveBean(JwtPublicKeys.class));
    }

    @Test
    void loadsKeyContentsSignsTokensAndServesThePublicJwks() throws Exception {
        RSAKey publicKey = new RSAKey.Builder((RSAPublicKey) testKey.getPublic()).keyID("active").build();
        configuredWith(new JWKSet(publicKey).toString()).run(context -> {
            assertThat(context).hasNotFailed().hasSingleBean(JwtPublicKeys.class);
            var token = SignedJWT.parse(context.getBean(RsaJwtSigner.class).issue(UUID.randomUUID()));
            assertThat(token.verify(new RSASSAVerifier((RSAPublicKey) testKey.getPublic()))).isTrue();
            assertThat(token.getHeader().getKeyID()).isEqualTo("active");
            var mvc = MockMvcBuilders.standaloneSetup(new JwksController(context.getBean(JwtPublicKeys.class))).build();

            mvc.perform(get("/.well-known/jwks.json")).andExpect(status().isOk())
                    .andExpect(jsonPath("$.keys[0].kid").value("active"))
                    .andExpect(jsonPath("$.keys[0].n").value(publicKey.getModulus().toString()))
                    .andExpect(jsonPath("$.keys[0].d").doesNotExist());
        });
    }

    @Test
    void rejectsMissingAndInvalidKeyContentsWithoutExposingThem() throws Exception {
        new ApplicationContextRunner().withUserConfiguration(LoginJwtConfig.class)
                .withPropertyValues("auth.login.jwt.enabled=true", "auth.login.jwt.issuer=https://auth.example.test",
                        "auth.login.jwt.audience=gateway-test", "auth.login.jwt.active-kid=active",
                        "auth.login.jwt.private-key-pem=", "auth.login.jwt.public-jwks=")
                .run(context -> assertThat(context.getStartupFailure())
                        .hasRootCauseMessage("Login JWT private key PEM is required"));

        configuredWith("").run(context -> assertThat(context.getStartupFailure())
                .hasRootCauseMessage("Login JWT public JWKS is required"));

        configuredWith("invalid-json").run(context -> assertThat(context.getStartupFailure())
                .hasRootCauseMessage("Cannot read login JWT public JWKS as JSON"));

        configuredWith("{\"secret-marker\":true}").run(context -> assertThat(context.getStartupFailure())
                .hasRootCauseMessage("Cannot read login JWT public JWKS as JSON"));

        configuredWith("{}")
                .withPropertyValues("auth.login.jwt.private-key-pem=invalid-private-secret-marker")
                .run(context -> {
                    assertThat(context.getStartupFailure())
                            .hasRootCauseMessage("Cannot read login JWT RSA private key as PKCS#8 PEM");
                    var trace = new StringWriter();
                    context.getStartupFailure().printStackTrace(new PrintWriter(trace));
                    assertThat(trace.toString()).doesNotContain("invalid-private-secret-marker");
                });
    }

    @Test
    void rejectsMismatchedKeysAndAnUnknownActiveKid() throws Exception {
        var generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        RSAKey otherPublicKey = new RSAKey.Builder((RSAPublicKey) generator.generateKeyPair().getPublic())
                .keyID("active").build();
        configuredWith(new JWKSet(otherPublicKey).toString()).run(context -> assertThat(context.getStartupFailure())
                .hasRootCauseMessage("Login JWT private key does not match the active public key"));

        RSAKey publicKey = new RSAKey.Builder((RSAPublicKey) testKey.getPublic()).keyID("other").build();
        configuredWith(new JWKSet(publicKey).toString()).run(context -> assertThat(context.getStartupFailure())
                .hasRootCauseMessage("Login JWKS does not contain the active signing key"));
    }

    @Test
    void rejectsPrivateKeyMaterialInThePublicJwks() throws Exception {
        RSAKey privateKey = new RSAKey.Builder((RSAPublicKey) testKey.getPublic())
                .privateKey((RSAPrivateKey) testKey.getPrivate()).keyID("active").build();
        configuredWith(new JWKSet(privateKey).toString(false)).run(context -> assertThat(context.getStartupFailure())
                .hasRootCauseMessage("Login JWKS must contain public RSA signing keys of at least 2048 bits"));
    }

    private ApplicationContextRunner configuredWith(String jwksContents) throws Exception {
        String privateKeyPem = "-----BEGIN PRIVATE KEY-----\n"
                + Base64.getMimeEncoder().encodeToString(testKey.getPrivate().getEncoded())
                + "\n-----END PRIVATE KEY-----\n";
        return new ApplicationContextRunner().withUserConfiguration(LoginJwtConfig.class)
                .withPropertyValues("auth.login.jwt.enabled=true", "auth.login.jwt.issuer=https://auth.example.test",
                        "auth.login.jwt.audience=gateway-test", "auth.login.jwt.active-kid=active",
                        "auth.login.jwt.private-key-pem=" + privateKeyPem,
                        "auth.login.jwt.public-jwks=" + jwksContents);
    }
}
