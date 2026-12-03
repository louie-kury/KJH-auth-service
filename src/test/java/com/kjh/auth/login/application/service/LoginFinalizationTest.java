package com.kjh.auth.login.application.service;

import com.kjh.auth.login.application.port.out.LoginCredentialCommit;
import com.kjh.auth.login.application.port.out.LoginCredentialCommit.CommitRequest;
import com.kjh.auth.login.application.port.out.RefreshTokenStore;
import com.kjh.auth.login.application.service.LoginCredentialVerifier.VerifiedCredentials;
import com.kjh.auth.login.application.service.RefreshTokenGenerator.IssuedToken;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class LoginFinalizationTest {
    private static final UUID ACCOUNT_UUID = UUID.fromString("12c23385-4df6-4beb-bef5-3985e245f4e4");
    private static final VerifiedCredentials CREDENTIALS =
            new VerifiedCredentials(12, ACCOUNT_UUID, "verified-test-hash", "replacement-test-hash");
    private static final CommitRequest REQUEST =
            new CommitRequest(12, ACCOUNT_UUID, "verified-test-hash", "replacement-test-hash");
    private static final IssuedToken TOKEN =
            new IssuedToken("test-refresh-value", "test-refresh-hash", Instant.parse("2026-12-06T00:00:00Z"));

    private final LoginCredentialCommit credentials = mock(LoginCredentialCommit.class);
    private final RefreshTokenGenerator generator = mock(RefreshTokenGenerator.class);
    private final RefreshTokenStore store = mock(RefreshTokenStore.class);
    private final LoginFinalization finalization = new LoginFinalization(credentials, generator, store);

    @Test
    void masksBothHashesInCommitRequestString() {
        assertThat(REQUEST.toString()).doesNotContain("verified-test-hash", "replacement-test-hash");
        assertThat(new CommitRequest(12, ACCOUNT_UUID, "verified-test-hash", null).toString())
                .doesNotContain("verified-test-hash");
    }

    @Test
    void returnsTokenOnlyAfterTheCredentialCommitAndHashStorage() {
        when(credentials.commit(REQUEST)).thenReturn(true);
        when(generator.generate()).thenReturn(TOKEN);

        assertThat(finalization.complete(CREDENTIALS)).isEqualTo(TOKEN);
        var order = inOrder(credentials, generator, store);
        order.verify(credentials).commit(REQUEST);
        order.verify(generator).generate();
        order.verify(store).save(ACCOUNT_UUID, TOKEN.hash(), TOKEN.expiresAt());
    }

    @Test
    void rejectsChangedCredentialsBeforeGeneratingOrStoringAToken() {
        when(credentials.commit(REQUEST)).thenReturn(false);

        assertThatExceptionOfType(LoginFinalization.RejectedException.class)
                .isThrownBy(() -> finalization.complete(CREDENTIALS));
        verifyNoInteractions(generator, store);
    }

    @Test
    void reportsCredentialCommitFailureWithoutGeneratingOrStoringAToken() {
        when(credentials.commit(REQUEST)).thenThrow(new LoginCredentialCommit.UnavailableException(
                new IllegalStateException("test credential commit outage")));

        assertThatExceptionOfType(LoginFinalization.UnavailableException.class)
                .isThrownBy(() -> finalization.complete(CREDENTIALS));
        verifyNoInteractions(generator, store);
    }

    @Test
    void reportsRedisTimeoutAfterTheCredentialCommitWithoutReturningAToken() {
        when(credentials.commit(REQUEST)).thenReturn(true);
        when(generator.generate()).thenReturn(TOKEN);
        doThrow(new RefreshTokenStore.UnavailableException(new IllegalStateException("test Redis timeout")))
                .when(store).save(ACCOUNT_UUID, TOKEN.hash(), TOKEN.expiresAt());

        assertThatExceptionOfType(LoginFinalization.UnavailableException.class)
                .isThrownBy(() -> finalization.complete(CREDENTIALS));
        var order = inOrder(credentials, generator, store);
        order.verify(credentials).commit(REQUEST);
        order.verify(generator).generate();
        order.verify(store).save(ACCOUNT_UUID, TOKEN.hash(), TOKEN.expiresAt());
        order.verifyNoMoreInteractions();
    }
}
