package com.kjh.auth.config;

import com.kjh.auth.adapter.in.web.controller.JwksController;
import com.kjh.auth.application.port.in.query.JwtPublicKeys;

import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.json.JsonMapper;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPublicKey;
import java.util.Base64;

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

    @TempDir
    private Path directory;

    @Test
    void loadsExternalKeysAndServesThePublicJwks() throws Exception {
        RSAKey publicKey = new RSAKey.Builder((RSAPublicKey) testKey.getPublic()).keyID("active").build();
        configuredWith(new JWKSet(publicKey).toString()).run(context -> {
            assertThat(context).hasNotFailed().hasSingleBean(JwtPublicKeys.class);
            var mvc = MockMvcBuilders.standaloneSetup(new JwksController(context.getBean(JwtPublicKeys.class), JsonMapper.builder().build())).build();

            mvc.perform(get("/.well-known/jwks.json")).andExpect(status().isOk())
                    .andExpect(jsonPath("$.keys[0].kid").value("active"))
                    .andExpect(jsonPath("$.keys[0].n").value(publicKey.getModulus().toString()))
                    .andExpect(jsonPath("$.keys[0].d").doesNotExist());
        });
    }

    @Test
    void rejectsIncompleteConfigurationAndAnInvalidPublicKeyFile() throws Exception {
        new ApplicationContextRunner().withUserConfiguration(LoginJwtConfig.class)
                .withPropertyValues("auth.login.jwt.enabled=true", "auth.login.jwt.issuer=https://auth.example.test",
                        "auth.login.jwt.audience=gateway-test", "auth.login.jwt.active-kid=active",
                        "auth.login.jwt.private-key-file=", "auth.login.jwt.public-jwks-file=")
                .run(context -> assertThat(context.getStartupFailure())
                        .hasRootCauseMessage("Login JWT private key file is required"));

        configuredWith("invalid-json").run(context -> assertThat(context.getStartupFailure())
                .hasRootCauseMessage("Cannot read login JWT public JWKS as JSON"));
    }

    private ApplicationContextRunner configuredWith(String jwksContents) throws Exception {
        String privateKeyPem = "-----BEGIN PRIVATE KEY-----\n"
                + Base64.getMimeEncoder().encodeToString(testKey.getPrivate().getEncoded())
                + "\n-----END PRIVATE KEY-----\n";
        Path privateKey = Files.writeString(directory.resolve("private-test.pem"), privateKeyPem);
        Path publicKeys = Files.writeString(directory.resolve("public-test.json"), jwksContents);
        return new ApplicationContextRunner().withUserConfiguration(LoginJwtConfig.class)
                .withPropertyValues("auth.login.jwt.enabled=true", "auth.login.jwt.issuer=https://auth.example.test",
                        "auth.login.jwt.audience=gateway-test", "auth.login.jwt.active-kid=active",
                        "auth.login.jwt.private-key-file=" + privateKey,
                        "auth.login.jwt.public-jwks-file=" + publicKeys);
    }
}
