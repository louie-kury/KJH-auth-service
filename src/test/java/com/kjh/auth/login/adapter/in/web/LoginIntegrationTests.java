package com.kjh.auth.login.adapter.in.web;

import com.kjh.auth.signup.application.port.out.VerificationEmailSender;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.crypto.RSASSAVerifier;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jwt.SignedJWT;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.interfaces.RSAPublicKey;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import static java.nio.charset.StandardCharsets.US_ASCII;
import static org.assertj.core.api.Assertions.assertThat;

@EnabledIfEnvironmentVariable(named = "AUTH001_TEST_MYSQL_PORT", matches = "[0-9]+")
@EnabledIfEnvironmentVariable(named = "AUTH001_TEST_REDIS_PORT", matches = "[0-9]+")
@MockitoBean(types = VerificationEmailSender.class, enforceOverride = true)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "server.address=127.0.0.1",
        "spring.config.import=optional:file:./missing-auth001-test-config.properties",
        "spring.datasource.username=auth001",
        "spring.datasource.password=auth001_test_password",
        "spring.flyway.enabled=true",
        "spring.data.redis.host=127.0.0.1",
        "spring.data.redis.password=",
        "auth.signup.email.hmac-key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "auth.login.jwt.enabled=true",
        "auth.login.jwt.issuer=https://auth.example.test",
        "auth.login.jwt.audience=gateway-test",
        "auth.login.jwt.active-kid=auth001-test",
        "auth.login.trusted-peers=127.0.0.1"
})
class LoginIntegrationTests {
    private static final String PASSWORD = " A caf\u00e9 test passphrase ";
    private static final RedisScript<Long> EXPIRY_MILLIS = RedisScript.of(
            "return redis.call('PEXPIRETIME', KEYS[1])", Long.class);
    private static Path keyDirectory;
    private static Path privateKeyFile;
    private static Path publicJwksFile;

    @DynamicPropertySource
    static void setIsolatedStorageAndSigningKey(DynamicPropertyRegistry properties) throws Exception {
        keyDirectory = Files.createTempDirectory("auth001-test-keys-");
        privateKeyFile = keyDirectory.resolve("test-private.pem");
        publicJwksFile = keyDirectory.resolve("test-public.json");
        var generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        var keys = generator.generateKeyPair();
        String privatePem = "-----BEGIN PRIVATE KEY-----\n"
                + Base64.getMimeEncoder().encodeToString(keys.getPrivate().getEncoded())
                + "\n-----END PRIVATE KEY-----\n";
        Files.writeString(privateKeyFile, privatePem);
        var publicKey = new RSAKey.Builder((RSAPublicKey) keys.getPublic()).keyID("auth001-test").build();
        Files.writeString(publicJwksFile, new JWKSet(publicKey).toString());

        properties.add("spring.datasource.url", () -> "jdbc:mysql://127.0.0.1:"
                + System.getenv("AUTH001_TEST_MYSQL_PORT") + "/svc_identity");
        properties.add("spring.data.redis.port", () -> System.getenv("AUTH001_TEST_REDIS_PORT"));
        properties.add("auth.login.jwt.private-key-file", privateKeyFile::toString);
        properties.add("auth.login.jwt.public-jwks-file", publicJwksFile::toString);
    }

    @AfterAll
    static void removeTestKeyFiles() throws Exception {
        if (keyDirectory == null) {
            return;
        }
        Files.deleteIfExists(privateKeyFile);
        Files.deleteIfExists(publicJwksFile);
        Files.deleteIfExists(keyDirectory);
    }

    @LocalServerPort
    private int port;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private StringRedisTemplate redis;

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final JsonMapper json = JsonMapper.builder().build();

    @Test
    void returnsSignedJwtAndStoresOnlyRefreshHashAfterCaseInsensitiveNfcLoginAndRehash() throws Exception {
        var olderEncoder = new Argon2PasswordEncoder(16, 32, 1, 8_192, 1);
        Account account = createAccount("ACTIVE", olderEncoder.encode(PASSWORD));
        String refreshKey = null;
        try {
            Instant beforeLogin = Instant.now();
            var response = login(account.loginId().toUpperCase(Locale.ROOT), " A cafe\u0301 test passphrase ", testIp());
            Instant afterLogin = Instant.now();

            assertThat(response.statusCode()).isEqualTo(200);
            assertThat(response.headers().firstValue("Cache-Control")).contains("no-store");
            var body = json.readTree(response.body());
            assertThat(body.path("code").asInt()).isEqualTo(200);
            String accessToken = body.path("data").path("accessToken").asString();
            String refreshToken = body.path("data").path("refreshToken").asString();
            var jwt = SignedJWT.parse(accessToken);
            var jwksResponse = http.send(HttpRequest.newBuilder(uri("/.well-known/jwks.json"))
                    .timeout(Duration.ofSeconds(5)).GET().build(), HttpResponse.BodyHandlers.ofString());
            assertThat(jwksResponse.statusCode()).isEqualTo(200);
            RSAKey publishedKey = (RSAKey) JWKSet.parse(jwksResponse.body()).getKeyByKeyId(jwt.getHeader().getKeyID());
            assertThat(publishedKey.isPrivate()).isFalse();
            assertThat(jwt.getHeader().getAlgorithm()).isEqualTo(JWSAlgorithm.RS256);
            assertThat(jwt.verify(new RSASSAVerifier(publishedKey))).isTrue();
            assertThat(jwt.getJWTClaimsSet().getSubject()).isEqualTo(account.uuid().toString());
            assertThat(jwt.getJWTClaimsSet().getIssuer()).isEqualTo("https://auth.example.test");
            assertThat(jwt.getJWTClaimsSet().getAudience()).containsExactly("gateway-test");
            assertThat(Duration.between(jwt.getJWTClaimsSet().getIssueTime().toInstant(),
                    jwt.getJWTClaimsSet().getExpirationTime().toInstant())).isEqualTo(Duration.ofMinutes(15));

            assertThat(Base64.getUrlDecoder().decode(refreshToken)).hasSize(32);
            String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(refreshToken.getBytes(US_ASCII)));
            refreshKey = "auth:login:refresh:" + hash;
            assertThat(redis.opsForValue().get(refreshKey)).isEqualTo(account.uuid().toString());
            assertThat(redis.hasKey("auth:login:refresh:" + refreshToken)).isFalse();
            assertThat(redis.execute(EXPIRY_MILLIS, List.of(refreshKey))).isBetween(
                    beforeLogin.plus(Duration.ofDays(7)).toEpochMilli(),
                    afterLogin.plus(Duration.ofDays(7)).toEpochMilli());

            String rehashed = jdbc.queryForObject("SELECT password_hash FROM login_credential WHERE account_id = ?",
                    String.class, account.id());
            assertThat(rehashed).startsWith("$argon2id$v=19$m=19456,t=2,p=1$");
            assertThat(new Argon2PasswordEncoder(16, 32, 1, 19_456, 2).matches(PASSWORD, rehashed)).isTrue();
        } finally {
            if (refreshKey != null) {
                redis.delete(refreshKey);
            }
            removeAccount(account);
        }
    }

    @Test
    void protectsTrustedIpBoundaryAndReturnsTheSameUnauthorizedErrorBeforeThrottling() throws Exception {
        var encoder = new Argon2PasswordEncoder(16, 32, 1, 19_456, 2);
        Account account = createAccount("SUSPENDED", encoder.encode(PASSWORD));
        try {
            assertThat(login(account.loginId(), PASSWORD, null).statusCode()).isEqualTo(403);

            String ip = testIp();
            var inactive = login(account.loginId(), PASSWORD, ip);
            var missing = login("unknown" + account.loginId().substring(5), PASSWORD, ip);
            jdbc.update("UPDATE account SET status = 'ACTIVE' WHERE id = ?", account.id());
            var wrongPassword = login(account.loginId(), PASSWORD.strip(), ip);
            assertThat(inactive.statusCode()).isEqualTo(401);
            assertThat(missing.statusCode()).isEqualTo(401);
            assertThat(wrongPassword.statusCode()).isEqualTo(401);
            assertThat(json.readTree(inactive.body()).path("errorCode").asString()).isEqualTo("INVALID_CREDENTIALS");
            assertThat(json.readTree(missing.body())).isEqualTo(json.readTree(inactive.body()));
            assertThat(json.readTree(wrongPassword.body())).isEqualTo(json.readTree(inactive.body()));

            var rateLimited = login(account.loginId(), PASSWORD, ip);
            assertThat(rateLimited.statusCode()).isEqualTo(429);
            assertThat(json.readTree(rateLimited.body()).path("errorCode").asString()).isEqualTo("RATE_LIMITED");
            assertThat(Long.parseLong(rateLimited.headers().firstValue("Retry-After").orElseThrow()))
                    .isBetween(1L, 10L);
        } finally {
            removeAccount(account);
        }
    }

    private HttpResponse<String> login(String loginId, String password, String clientIp) throws Exception {
        var request = HttpRequest.newBuilder(uri("/api/auth/login"))
                .timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(
                        Map.of("loginId", loginId, "password", password))));
        if (clientIp != null) {
            request.header("X-Client-IP", clientIp);
        }
        return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private URI uri(String path) {
        return URI.create("http://127.0.0.1:" + port + path);
    }

    private Account createAccount(String status, String passwordHash) {
        UUID uuid = UUID.randomUUID();
        String loginId = "login" + uuid.toString().substring(0, 8);
        jdbc.update("""
                INSERT INTO account (uuid, status, name, phone_number, gender, birth_date, address,
                                     email, terms_agreed, created_at, updated_at)
                VALUES (?, ?, 'Test User', '01000000000', 'UNKNOWN', '2000-01-01',
                        'Test Address', ?, TRUE, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                """, uuid.toString(), status, uuid + "@example.test");
        Long id = jdbc.queryForObject("SELECT id FROM account WHERE uuid = ?", Long.class, uuid.toString());
        jdbc.update("""
                INSERT INTO login_credential (account_id, login_id, password_hash, created_at, updated_at)
                VALUES (?, ?, ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                """, id, loginId, passwordHash);
        return new Account(id, uuid, loginId);
    }

    private void removeAccount(Account account) {
        jdbc.update("DELETE FROM login_credential WHERE account_id = ?", account.id());
        jdbc.update("DELETE FROM account WHERE id = ?", account.id());
    }

    private static String testIp() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        return "2001:db8::" + suffix.substring(0, 4) + ":" + suffix.substring(4);
    }

    private record Account(long id, UUID uuid, String loginId) {
    }
}
