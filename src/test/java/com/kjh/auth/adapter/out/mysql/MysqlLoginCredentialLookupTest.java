package com.kjh.auth.adapter.out.mysql;

import com.kjh.auth.adapter.out.mysql.repository.LoginCredentialRepository;
import com.kjh.auth.adapter.out.mysql.repository.LoginCredentialSnapshot;

import com.kjh.auth.application.port.out.LoginCredentialLookup;
import com.kjh.auth.domain.model.LoginId;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;

import java.time.LocalDateTime;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class MysqlLoginCredentialLookupTest {
    @Test
    void mapsSnapshotToCredentialAndPreservesNullableHash() {
        var repository = mock(LoginCredentialRepository.class);
        UUID uuid = UUID.randomUUID();
        var snapshot = new LoginCredentialSnapshot(42L, uuid.toString().toUpperCase(Locale.ROOT), null, true,
                LocalDateTime.of(2026, 1, 1, 0, 0));
        when(repository.findForLogin("User123")).thenReturn(Optional.of(snapshot));

        var credential = new MysqlLoginCredentialLookup(repository).findByLoginId(new LoginId("User123"))
                .orElseThrow();

        assertThat(credential.accountId()).isEqualTo(42L);
        assertThat(credential.accountUuid()).isEqualTo(uuid);
        assertThat(credential.passwordHash()).isNull();
        assertThat(credential.eligible()).isFalse();
    }

    @Test
    void distinguishesMissingCredentialFromRepositoryFailure() {
        var repository = mock(LoginCredentialRepository.class);
        var failure = new DataAccessResourceFailureException("private database detail");
        when(repository.findForLogin("Missing")).thenReturn(Optional.empty());
        when(repository.findForLogin("Failure")).thenThrow(failure);
        var lookup = new MysqlLoginCredentialLookup(repository);

        assertThat(lookup.findByLoginId(new LoginId("Missing"))).isEmpty();
        assertThatThrownBy(() -> lookup.findByLoginId(new LoginId("Failure")))
                .isInstanceOf(LoginCredentialLookup.UnavailableException.class)
                .hasCause(failure);
    }
}
