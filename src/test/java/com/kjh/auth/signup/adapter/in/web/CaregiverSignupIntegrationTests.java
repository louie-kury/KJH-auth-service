package com.kjh.auth.signup.adapter.in.web;

import com.jayway.jsonpath.JsonPath;
import com.kjh.auth.signup.application.port.out.VerificationEmailSender;
import com.kjh.auth.signup.adapter.out.redis.SignupEmailProofAdapter;
import com.kjh.auth.signup.application.exception.CaregiverSignupException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.data.redis.core.script.RedisScript;
import org.mockito.ArgumentMatchers;
import com.kjh.auth.account.domain.Email;
import org.mockito.ArgumentCaptor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeEach;
import com.kjh.auth.account.domain.ProfileSetupStatus;
import com.kjh.auth.signup.adapter.out.http.GatewayMemberProfileAdapter;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;

@EnabledIfEnvironmentVariable(named = "AUTH005_INTEGRATION_TEST", matches = "true")
@ExtendWith(OutputCaptureExtension.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "server.address=127.0.0.1",
        "auth.member.retry-enabled=false",
        "spring.config.import=optional:file:./missing-auth005-test-config.properties",
        "spring.datasource.url=${AUTH005_MYSQL_URL}",
        "spring.datasource.username=${AUTH005_MYSQL_USERNAME}",
        "spring.datasource.password=${AUTH005_MYSQL_PASSWORD:}",
        "spring.flyway.enabled=true",
        "spring.data.redis.host=127.0.0.1",
        "spring.data.redis.port=${AUTH005_REDIS_PORT}",
        "spring.data.redis.password=",
        "auth.signup.email.from=auth@example.test",
        "auth.signup.email.hmac-key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="
})
class CaregiverSignupIntegrationTests {
    private static final String PASSWORD = "Paws Lead 324 Walks";

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private StringRedisTemplate redis;

    @MockitoBean
    private VerificationEmailSender mail;

    @MockitoBean
    private GatewayMemberProfileAdapter member;

    @BeforeEach
    void memberOwnsNicknameUniqueness() {
        var byUuid = new java.util.concurrent.ConcurrentHashMap<String, String>();
        var owners = new java.util.concurrent.ConcurrentHashMap<String, String>();
        when(member.create(anyString(), anyString())).thenAnswer(call -> {
            String uuid = call.getArgument(0);
            String nickname = call.getArgument(1);
            if (byUuid.containsKey(uuid)) {
                return ProfileSetupStatus.COMPLETED;
            }
            String owner = owners.putIfAbsent(nickname.toLowerCase(Locale.ROOT), uuid);
            if (owner != null && !owner.equals(uuid)) {
                return ProfileSetupStatus.NICKNAME_CONFLICT;
            }
            byUuid.put(uuid, nickname);
            return ProfileSetupStatus.COMPLETED;
        });
    }

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final JsonMapper json = JsonMapper.builder().build();
    private final List<Signup> fixtures = new ArrayList<>();

    @Test
    void revokedProofCannotSignupAndRepeatedRevocationLeavesCodeAndCountersIntact() throws Exception {
        Signup signup = issueProof(randomNickname());
        String emailId = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(signup.email().getBytes(StandardCharsets.US_ASCII)));
        List<String> preservedKeys = List.of("code:", "cooldown:", "send:email:", "verify:email:")
                .stream().map(prefix -> "auth:{signup-email}:" + prefix + emailId).toList();
        for (String key : preservedKeys) {
            redis.opsForValue().set(key, "unchanged", Duration.ofMinutes(5));
        }

        assertThat(revoke(signup).statusCode()).isEqualTo(200);
        assertThat(redis.hasKey(signup.proofKey())).isFalse();
        assertThat(revoke(signup).statusCode()).isEqualTo(200);
        assertError(send(signup), 400, "EMAIL_VERIFICATION_PROOF_INVALID");
        assertNoSignupRows(signup);
        for (String key : preservedKeys) {
            assertThat(redis.opsForValue().get(key)).isEqualTo("unchanged");
        }
    }

    @Test
    void revocationAcknowledgesExpiredConsumedAndWrongPurposeProofsWithoutDeletingOtherPurposes() throws Exception {
        Signup expired = issueProof(randomNickname());
        redis.expireAt(expired.proofKey(), Instant.EPOCH);
        assertThat(revoke(expired).statusCode()).isEqualTo(200);

        Signup consumed = issueProof(randomNickname());
        assertThat(send(consumed).statusCode()).isEqualTo(201);
        assertThat(revoke(consumed).statusCode()).isEqualTo(200);

        Signup otherPurpose = issueProof(randomNickname());
        String stored = "PASSWORD_RESET\n" + otherPurpose.email();
        redis.opsForValue().set(otherPurpose.proofKey(), stored, Duration.ofMinutes(2));
        assertThat(revoke(otherPurpose).statusCode()).isEqualTo(200);
        assertThat(redis.opsForValue().get(otherPurpose.proofKey())).isEqualTo(stored);
        assertError(send(otherPurpose), 400, "EMAIL_VERIFICATION_PROOF_INVALID");
        assertNoSignupRows(otherPurpose);
    }

    @AfterEach
    void removeFixtures() throws Exception {
        for (Signup signup : fixtures) {
            jdbc.update("""
                    DELETE p FROM user_profile p JOIN account a ON a.id = p.account_id
                    WHERE a.email = ?
                    """, signup.email());
            jdbc.update("""
                    DELETE l FROM login_credential l JOIN account a ON a.id = l.account_id
                    WHERE a.email = ?
                    """, signup.email());
            jdbc.update("DELETE FROM account WHERE email = ?", signup.email());
            redis.delete(signup.proofKey());
            redis.delete(signup.proofKey().replace(":proof:", ":proof-claim:"));
            String emailId = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(new Email(signup.email()).value().getBytes(StandardCharsets.US_ASCII)));
            for (String prefix : List.of("pending:", "code:", "cooldown:", "send:email:", "verify:email:")) {
                redis.delete("auth:{signup-email}:" + prefix + emailId);
            }
        }
    }

    @Test
    void rejectsRegisteredAndWithdrawnEmailsBeforeSendingOrIssuingProofs() throws Exception {
        for (String status : List.of("ACTIVE", "WITHDRAWN")) {
            Signup signup = issueProof(randomNickname());
            assertThat(send(signup).statusCode()).isEqualTo(201);
            jdbc.update("UPDATE account SET email = ? WHERE email = ?",
                    signup.email().toUpperCase(Locale.ROOT), signup.email());
            if (status.equals("WITHDRAWN")) {
                jdbc.update("UPDATE account SET status = 'WITHDRAWN', deleted_at = CURRENT_TIMESTAMP WHERE email = ?",
                        signup.email());
            }
            assertError(emailRequest("code", signup.email().toUpperCase(Locale.ROOT), "123456"), 409, "EMAIL_ALREADY_EXISTS");
            var verified = emailRequest("verify", signup.email(), "123456");
            assertError(verified, 409, "EMAIL_ALREADY_EXISTS");
            assertThat(verified.body()).doesNotContain("emailVerificationProof");
        }
        verifyNoInteractions(mail);
    }

    @Test
    void databaseUniqueConstraintRejectsCaseVariantsWithoutApplicationNormalization() throws Exception {
        Signup first = issueProof(randomNickname());
        Signup second = issueProof(randomNickname());
        assertThat(send(first).statusCode()).isEqualTo(201);
        assertThat(send(second).statusCode()).isEqualTo(201);

        assertThatThrownBy(() -> jdbc.update("UPDATE account SET email = ? WHERE email = ?",
                first.email().toUpperCase(Locale.ROOT), second.email()))
                .isInstanceOf(org.springframework.dao.DuplicateKeyException.class);
        assertThat(jdbc.queryForObject("SELECT email FROM account WHERE email = ?", String.class, second.email()))
                .isEqualTo(second.email());
    }

    @Test
    void sendsVerifiesAndConsumesSignupProofAcrossEmailCaseVariants() throws Exception {
        Signup signup = newSignup(randomNickname());
        assertThat(emailRequest("code", signup.email().toUpperCase(Locale.ROOT), "123456").statusCode()).isEqualTo(202);
        var code = ArgumentCaptor.forClass(String.class);
        verify(mail).send(eq(new Email(signup.email())), code.capture());

        var verified = emailRequest("verify", signup.email(), code.getValue());

        assertThat(verified.statusCode()).isEqualTo(200);
        String proof = JsonPath.read(verified.body(), "$.data.emailVerificationProof");
        String key = "auth:{signup-email}:proof:" + HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(proof.getBytes(StandardCharsets.US_ASCII)));
        assertThat(redis.opsForValue().get(key)).isEqualTo("CAREGIVER_SIGNUP\n" + signup.email());
        Signup mixedCase = new Signup(signup.loginId(), signup.nickname(), signup.email().toUpperCase(Locale.ROOT), proof, key);
        fixtures.add(mixedCase);
        assertThat(send(mixedCase).statusCode()).isEqualTo(201);
        assertThat(redis.hasKey(key)).isFalse();
        assertError(emailRequest("code", signup.email(), "123456"), 409, "EMAIL_ALREADY_EXISTS");
    }

    @Test
    void rejectsAnEmailRegisteredAfterSendingEvenWithTheCorrectCode() throws Exception {
        Signup signup = issueProof(randomNickname());
        assertThat(emailRequest("code", signup.email(), "123456").statusCode()).isEqualTo(202);
        var code = ArgumentCaptor.forClass(String.class);
        verify(mail).send(eq(new Email(signup.email())), code.capture());
        assertThat(send(signup).statusCode()).isEqualTo(201);

        var verified = emailRequest("verify", signup.email(), code.getValue());

        assertError(verified, 409, "EMAIL_ALREADY_EXISTS");
        assertThat(verified.body()).doesNotContain("emailVerificationProof");
        String emailId = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(signup.email().getBytes(StandardCharsets.US_ASCII)));
        assertThat(redis.hasKey("auth:{signup-email}:code:" + emailId)).isTrue();
    }

    private HttpResponse<String> emailRequest(String action, String email, String code) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port
                        + "/api/auth/signup/email/" + action))
                .timeout(Duration.ofSeconds(20))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofByteArray(json.writeValueAsBytes(Map.of(
                        "email", email, "code", code))))
                .build();
        return http.send(request, HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void consumesOneProofOnlyOnceAndStoresVerifiableSaltedHashes() throws Exception {
        Signup signup = issueProof(randomNickname());
        var first = http.sendAsync(request(signup), HttpResponse.BodyHandlers.ofString());
        var second = http.sendAsync(request(signup), HttpResponse.BodyHandlers.ofString());
        var a = first.join();
        var b = second.join();

        assertThat(new int[]{a.statusCode(), b.statusCode()}).contains(201);
        var rejected = a.statusCode() == 201 ? b : a;
        assertThat(rejected.statusCode()).isIn(400, 409, 503);
        var created = a.statusCode() == 201 ? a : b;
        assertThat(JsonPath.<Integer>read(created.body(), "$.code")).isEqualTo(201);
        String uuid = JsonPath.read(created.body(), "$.data.uuid");
        assertThat(UUID.fromString(uuid).toString()).isEqualTo(uuid);
        assertThat(jdbc.queryForObject("SELECT uuid FROM account WHERE email = ?", String.class, signup.email()))
                .isEqualTo(uuid);
        assertThat(jdbc.queryForObject("""
                SELECT a.created_at = a.updated_at AND l.created_at = l.updated_at
                       AND p.created_at = p.updated_at
                       AND a.created_at BETWEEN CURRENT_TIMESTAMP - INTERVAL 1 MINUTE AND CURRENT_TIMESTAMP
                       AND l.created_at BETWEEN CURRENT_TIMESTAMP - INTERVAL 1 MINUTE AND CURRENT_TIMESTAMP
                       AND p.created_at BETWEEN CURRENT_TIMESTAMP - INTERVAL 1 MINUTE AND CURRENT_TIMESTAMP
                FROM account a
                JOIN login_credential l ON l.account_id = a.id
                JOIN user_profile p ON p.account_id = a.id
                WHERE a.email = ?
                """, Boolean.class, signup.email())).isTrue();
        assertThat(JsonPath.<String>read(created.body(), "$.data.loginId")).isEqualTo(signup.loginId());
        assertThat(JsonPath.<String>read(created.body(), "$.data.nickname")).isEqualTo(signup.nickname());
        assertError(rejected, rejected.statusCode(), rejected.statusCode() == 400 ? "EMAIL_VERIFICATION_PROOF_INVALID"
                : rejected.statusCode() == 409 ? "LOGIN_ID_ALREADY_EXISTS" : "SERVICE_UNAVAILABLE");
        assertThat(redis.hasKey(signup.proofKey())).isFalse();
        String firstHash = readPasswordHash(signup);

        Signup another = issueProof(randomNickname());
        assertThat(send(another).statusCode()).isEqualTo(201);
        String secondHash = readPasswordHash(another);

        Argon2PasswordEncoder encoder = Argon2PasswordEncoder.defaultsForSpringSecurity_v5_8();
        assertThat(firstHash).startsWith("$argon2id$").isNotEqualTo(secondHash);
        assertThat(secondHash).startsWith("$argon2id$");
        assertThat(encoder.matches(PASSWORD, firstHash)).isTrue();
        assertThat(encoder.matches(PASSWORD, secondHash)).isTrue();
    }

    @Test
    void retainsTheAccountAndResumesTheSameUuidAfterMemberNicknameConflict(CapturedOutput output) throws Exception {
        String nickname = randomNickname();
        Signup first = issueProof(nickname);
        Signup second = issueProof("m" + nickname.substring(1));
        var firstRequest = http.sendAsync(request(first), HttpResponse.BodyHandlers.ofString());
        var secondRequest = http.sendAsync(request(second), HttpResponse.BodyHandlers.ofString());
        var a = firstRequest.join();
        var b = secondRequest.join();

        assertThat(new int[]{a.statusCode(), b.statusCode()}).containsExactlyInAnyOrder(201, 409);
        assertError(a.statusCode() == 409 ? a : b, 409, "NICKNAME_ALREADY_EXISTS");
        Signup winner = a.statusCode() == 201 ? first : second;
        Signup loser = a.statusCode() == 409 ? first : second;
        assertThat(readPasswordHash(winner)).startsWith("$argon2id$");
        String originalUuid = jdbc.queryForObject("SELECT uuid FROM account WHERE email = ?", String.class,
                loser.email());
        assertThat(jdbc.queryForObject("SELECT profile_setup_status FROM account WHERE email = ?", String.class,
                loser.email())).isEqualTo("NICKNAME_CONFLICT");
        assertThat(redis.hasKey(loser.proofKey())).isFalse();
        Signup corrected = new Signup(loser.loginId(), randomNickname(), loser.email(), "", loser.proofKey());
        var resumed = send(corrected);
        assertThat(resumed.statusCode()).isEqualTo(201);
        assertThat(JsonPath.<String>read(resumed.body(), "$.data.uuid")).isEqualTo(originalUuid);
        assertThat(jdbc.queryForObject("SELECT profile_setup_status FROM account WHERE email = ?", String.class,
                loser.email())).isEqualTo("COMPLETED");
        assertThat(output.getAll().toLowerCase(Locale.ROOT).contains(nickname.toLowerCase(Locale.ROOT)))
                .as("Duplicate nickname must not appear in application logs").isFalse();
    }

    @Test
    void leavesProofAvailableForTheVerifiedEmailWhenAnotherAddressIsSubmitted() throws Exception {
        Signup verified = issueProof(randomNickname());
        Signup mismatched = new Signup(verified.loginId(), verified.nickname(),
                "Different" + verified.email(), verified.proof(), verified.proofKey());
        fixtures.add(mismatched);

        var rejected = send(mismatched);
        assertError(rejected, 400, "EMAIL_VERIFICATION_EMAIL_MISMATCH");
        assertThat(JsonPath.<String>read(rejected.body(), "$.message"))
                .isEqualTo("가입 이메일이 인증한 이메일과 다릅니다. 인증한 이메일로 수정하거나 변경한 이메일로 다시 인증해 주세요.");
        assertThat(redis.hasKey(verified.proofKey())).isTrue();
        assertThat(send(verified).statusCode()).isEqualTo(201);
        assertThat(redis.hasKey(verified.proofKey())).isFalse();
    }

    @Test
    void rejectsMissingExpiredAndWrongPurposeProofsWithoutSavingAnAccount() throws Exception {
        Signup missing = newSignup(randomNickname());
        Signup expired = issueProof(randomNickname());
        Signup wrongPurpose = newSignup(randomNickname());
        assertThat(redis.expireAt(expired.proofKey(), Instant.EPOCH)).isTrue();
        assertThat(redis.hasKey(expired.proofKey())).isFalse();
        redis.opsForValue().set(wrongPurpose.proofKey(),
                "PASSWORD_RESET\n" + wrongPurpose.email(), Duration.ofMinutes(10));

        for (Signup rejected : List.of(missing, expired, wrongPurpose)) {
            assertError(send(rejected), 400, "EMAIL_VERIFICATION_PROOF_INVALID");
            assertNoSignupRows(rejected);
        }
        assertThat(redis.opsForValue().get(wrongPurpose.proofKey()))
                .isEqualTo("PASSWORD_RESET\n" + wrongPurpose.email());
    }

    @Test
    void preservesProofsAfterDuplicateEmailAndLoginIdAndAllowsCorrectedLoginId(CapturedOutput output) throws Exception {
        Signup existing = issueProof(randomNickname());
        assertThat(send(existing).statusCode()).isEqualTo(201);
        Signup emailAttempt = newSignup(randomNickname());
        Signup duplicateEmail = new Signup(emailAttempt.loginId(), emailAttempt.nickname(),
                existing.email().toUpperCase(Locale.ROOT), emailAttempt.proof(), emailAttempt.proofKey());
        Signup loginAttempt = newSignup(randomNickname());
        Signup duplicateLogin = new Signup(existing.loginId().toLowerCase(Locale.ROOT), loginAttempt.nickname(),
                loginAttempt.email(), loginAttempt.proof(), loginAttempt.proofKey());
        storeProof(duplicateEmail);
        storeProof(duplicateLogin);
        redis.expire(duplicateEmail.proofKey(), Duration.ofMinutes(2));
        redis.expire(duplicateLogin.proofKey(), Duration.ofMinutes(2));

        long emailTtl = redis.getExpire(duplicateEmail.proofKey());
        long loginTtl = redis.getExpire(duplicateLogin.proofKey());
        assertError(send(duplicateEmail), 409, "EMAIL_ALREADY_EXISTS");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM login_credential WHERE login_id = ?",
                Integer.class, duplicateEmail.loginId())).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM user_profile WHERE nickname = ?",
                Integer.class, duplicateEmail.nickname())).isZero();
        assertThat(redis.getExpire(duplicateEmail.proofKey())).isPositive().isLessThanOrEqualTo(emailTtl);
        assertError(send(duplicateEmail), 409, "EMAIL_ALREADY_EXISTS");

        assertError(send(duplicateLogin), 409, "LOGIN_ID_ALREADY_EXISTS");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM account WHERE email = ?",
                Integer.class, duplicateLogin.email())).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM user_profile WHERE nickname = ?",
                Integer.class, duplicateLogin.nickname())).isZero();
        assertThat(redis.getExpire(duplicateLogin.proofKey())).isPositive().isLessThanOrEqualTo(loginTtl);
        Signup corrected = new Signup(loginAttempt.loginId(), duplicateLogin.nickname(), duplicateLogin.email(),
                duplicateLogin.proof(), duplicateLogin.proofKey());
        assertThat(send(corrected).statusCode()).isEqualTo(201);
        assertThat(redis.hasKey(duplicateLogin.proofKey())).isFalse();
        assertThat(readPasswordHash(existing)).startsWith("$argon2id$");
        String logs = output.getAll().toLowerCase(Locale.ROOT);
        assertThat(logs.contains(existing.email()) || logs.contains(existing.loginId().toLowerCase(Locale.ROOT)))
                .as("Duplicate email and login ID must not appear in application logs").isFalse();
    }

    private void assertNoSignupRows(Signup signup) {
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM account WHERE email = ?",
                Integer.class, signup.email())).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM login_credential WHERE login_id = ?",
                Integer.class, signup.loginId())).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM user_profile WHERE nickname = ?",
                Integer.class, signup.nickname())).isZero();
    }

    private String readPasswordHash(Signup signup) {
        return jdbc.queryForObject("""
                SELECT a.status,a.terms_agreed,l.login_id,l.password_hash,p.nickname,p.user_type
                FROM account a
                JOIN login_credential l ON l.account_id=a.id
                JOIN user_profile p ON p.account_id=a.id
                WHERE a.email=?
                """, (row, index) -> {
                    assertThat(row.getString("status")).isEqualTo("ACTIVE");
                    assertThat(row.getBoolean("terms_agreed")).isTrue();
                    assertThat(row.getString("login_id")).isEqualTo(signup.loginId());
                    assertThat(row.getString("nickname")).isEqualTo(signup.nickname());
                    assertThat(row.getString("user_type")).isEqualTo("CAREGIVER");
                    return row.getString("password_hash");
                }, signup.email());
    }

    private Signup issueProof(String nickname) throws Exception {
        Signup signup = newSignup(nickname);
        storeProof(signup);
        return signup;
    }

    private Signup newSignup(String nickname) throws Exception {
        String suffix = UUID.randomUUID().toString().replace("-", "");
        String email = "keeper" + suffix + "@example.test";
        var digest = MessageDigest.getInstance("SHA-256");
        String proof = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(digest.digest(suffix.getBytes(StandardCharsets.US_ASCII)));
        String proofKey = "auth:{signup-email}:proof:"
                + HexFormat.of().formatHex(digest.digest(proof.getBytes(StandardCharsets.US_ASCII)));
        Signup signup = new Signup("Keeper" + suffix.substring(0, 14), nickname, email, proof, proofKey);
        fixtures.add(signup);
        return signup;
    }

    private void storeProof(Signup signup) {
        redis.opsForValue().set(signup.proofKey(), "CAREGIVER_SIGNUP\n" + new Email(signup.email()).value(), Duration.ofMinutes(10));
    }

    @Test
    void claimPreservesExpiryAndOnlyItsOwnerCanReleaseOrConsume() throws Exception {
        Signup signup = issueProof(randomNickname());
        redis.expire(signup.proofKey(), Duration.ofSeconds(120));
        var proofs = new SignupEmailProofAdapter(redis);
        byte[] hash = MessageDigest.getInstance("SHA-256").digest(signup.proof().getBytes(StandardCharsets.US_ASCII));
        String claimKey = signup.proofKey().replace(":proof:", ":proof-claim:");
        long originalTtl = redis.getExpire(signup.proofKey(), java.util.concurrent.TimeUnit.MILLISECONDS);

        assertThat(proofs.claim(new Email(signup.email()), hash, "owner-a")).isTrue();
        assertThat(redis.getExpire(claimKey, java.util.concurrent.TimeUnit.MILLISECONDS))
                .isPositive().isLessThanOrEqualTo(originalTtl);
        assertThat(redis.getExpire(signup.proofKey(), java.util.concurrent.TimeUnit.MILLISECONDS))
                .isPositive().isLessThanOrEqualTo(originalTtl);
        proofs.release(hash, "owner-b");
        proofs.consume(new Email(signup.email()), hash, "owner-b");
        assertThat(redis.opsForValue().get(claimKey)).isEqualTo("owner-a");
        assertThat(redis.hasKey(signup.proofKey())).isTrue();
        assertThatThrownBy(() -> proofs.claim(new Email(signup.email()), hash, "owner-b"))
                .isInstanceOfSatisfying(CaregiverSignupException.class, exception ->
                        assertThat(exception.error()).isEqualTo(CaregiverSignupException.Error.SERVICE_UNAVAILABLE));

        proofs.release(hash, "owner-a");
        assertThat(proofs.claim(new Email(signup.email()), hash, "owner-b")).isTrue();
        assertThat(redis.getExpire(claimKey, java.util.concurrent.TimeUnit.MILLISECONDS))
                .isPositive().isLessThanOrEqualTo(originalTtl);
        proofs.revoke(hash);
        assertThat(redis.opsForValue().get(claimKey)).isEqualTo("owner-b");
        proofs.consume(new Email(signup.email()), hash, "owner-b");
        assertThat(redis.hasKey(claimKey)).isFalse();
        assertThat(redis.hasKey(signup.proofKey())).isFalse();
    }

    @Test
    void consumptionOutageRetainsClaimAndPreventsAnotherAttempt() throws Exception {
        Signup signup = issueProof(randomNickname());
        byte[] hash = MessageDigest.getInstance("SHA-256").digest(signup.proof().getBytes(StandardCharsets.US_ASCII));
        var proofs = new SignupEmailProofAdapter(redis);
        assertThat(proofs.claim(new Email(signup.email()), hash, "owner-a")).isTrue();
        var unavailableRedis = mock(StringRedisTemplate.class);
        when(unavailableRedis.execute(ArgumentMatchers.<RedisScript<Long>>any(), anyList(), anyString(), anyString()))
                .thenThrow(new DataAccessResourceFailureException("Test Redis outage"));

        new SignupEmailProofAdapter(unavailableRedis).consume(new Email(signup.email()), hash, "owner-a");

        assertThat(redis.opsForValue().get(signup.proofKey().replace(":proof:", ":proof-claim:")))
                .isEqualTo("owner-a");
        assertThat(redis.hasKey(signup.proofKey())).isTrue();
        assertError(send(signup), 503, "SERVICE_UNAVAILABLE");
        assertNoSignupRows(signup);
    }

    private static String randomNickname() {
        return "M" + UUID.randomUUID().toString().substring(0, 8);
    }

    private HttpResponse<String> send(Signup signup) throws Exception {
        return http.send(request(signup), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> revoke(Signup signup) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port
                        + "/api/auth/signup/email/proof/revoke"))
                .timeout(Duration.ofSeconds(20))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofByteArray(json.writeValueAsBytes(
                        Map.of("emailVerificationProof", signup.proof()))))
                .build();
        return http.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private HttpRequest request(Signup signup) {
        Map<String, Object> body = new LinkedHashMap<>(Map.of(
                "loginId", signup.loginId(),
                "name", "홍길동",
                "nickname", signup.nickname(),
                "password", PASSWORD,
                "phoneNumber", "01012345678",
                "gender", "FEMALE",
                "birthDate", "2000-02-29",
                "address", "서울시 테스트길 10",
                "termsAgreed", true,
                "email", signup.email()));
        body.put("emailVerificationProof", signup.proof());
        return HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/auth/signup/caregiver"))
                .timeout(Duration.ofSeconds(20))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofByteArray(json.writeValueAsBytes(body)))
                .build();
    }

    private static void assertError(HttpResponse<String> response, int status, String errorCode) {
        assertThat(response.statusCode()).isEqualTo(status);
        assertThat(JsonPath.<String>read(response.body(), "$.errorCode")).isEqualTo(errorCode);
    }

    private record Signup(String loginId, String nickname, String email, String proof, String proofKey) {
    }
}
