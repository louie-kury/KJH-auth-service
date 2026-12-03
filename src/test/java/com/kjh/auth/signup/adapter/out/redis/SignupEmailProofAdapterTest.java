package com.kjh.auth.signup.adapter.out.redis;

import com.kjh.auth.signup.application.exception.CaregiverSignupException;
import com.kjh.auth.signup.application.exception.EmailVerificationException;
import com.kjh.auth.account.domain.Email;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SignupEmailProofAdapterTest {
    private static final Email EMAIL = new Email("keeper@example.test");
    private static final byte[] HASH = new byte[32];
    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    private final SignupEmailProofAdapter proofs = new SignupEmailProofAdapter(redis);

    @Test
    void validationOutagePreventsSignup() {
        when(redis.execute(ArgumentMatchers.<RedisScript<Long>>any(), anyList(), anyString(), anyString(), anyString()))
                .thenThrow(new DataAccessResourceFailureException("Test Redis outage"));

        assertUnavailable(() -> proofs.claim(EMAIL, HASH, "owner"));
    }

    @Test
    void missingValidationResultPreventsSignup() {
        assertUnavailable(() -> proofs.claim(EMAIL, HASH, "owner"));
    }

    @Test
    void consumptionOutageDoesNotFailCommittedSignup() {
        when(redis.execute(ArgumentMatchers.<RedisScript<Long>>any(), anyList(), anyString(), anyString()))
                .thenThrow(new DataAccessResourceFailureException("Test Redis outage"));

        assertThatCode(() -> proofs.consume(EMAIL, HASH, "owner")).doesNotThrowAnyException();
    }

    @Test
    void missingConsumptionResultDoesNotFailCommittedSignup() {
        assertThatCode(() -> proofs.consume(EMAIL, HASH, "owner")).doesNotThrowAnyException();
    }

    @Test
    void busyClaimPreventsSignup() {
        when(redis.execute(ArgumentMatchers.<RedisScript<Long>>any(), anyList(), anyString(), anyString(), anyString()))
                .thenReturn(-2L);
        assertUnavailable(() -> proofs.claim(EMAIL, HASH, "owner"));
    }

    @Test
    void releaseOutageDoesNotReplaceTheOriginalSignupFailure() {
        when(redis.execute(ArgumentMatchers.<RedisScript<Long>>any(), anyList(), anyString()))
                .thenThrow(new DataAccessResourceFailureException("Test Redis outage"));
        assertThatCode(() -> proofs.release(HASH, "owner")).doesNotThrowAnyException();
    }

    @Test
    void revocationOutageIsReportedInsteadOfAcknowledgingDeletion() {
        when(redis.execute(ArgumentMatchers.<RedisScript<Long>>any(), anyList(), anyString()))
                .thenThrow(new DataAccessResourceFailureException("Test Redis outage"));

        assertThatThrownBy(() -> proofs.revoke(HASH))
                .isInstanceOfSatisfying(EmailVerificationException.class, exception ->
                        assertThat(exception.error()).isEqualTo(EmailVerificationException.Error.SERVICE_UNAVAILABLE));
    }

    @Test
    void missingRevocationResultIsReportedInsteadOfAcknowledgingDeletion() {
        assertThatThrownBy(() -> proofs.revoke(HASH))
                .isInstanceOfSatisfying(EmailVerificationException.class, exception ->
                        assertThat(exception.error()).isEqualTo(EmailVerificationException.Error.SERVICE_UNAVAILABLE));
    }

    private static void assertUnavailable(ThrowingCallable call) {
        assertThatThrownBy(call).isInstanceOfSatisfying(CaregiverSignupException.class,
                exception -> assertThat(exception.error())
                        .isEqualTo(CaregiverSignupException.Error.SERVICE_UNAVAILABLE));
    }
}
