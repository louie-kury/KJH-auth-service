package com.kjh.auth.adapter.out.mysql;

import com.kjh.auth.application.port.out.LoginCredentialLookup;
import com.kjh.auth.domain.model.LoginId;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class MysqlLoginCredentialLookupTest {
    @Test
    void mapsDetachedEntityToCredentialAndPreservesNullableHash() {
        var repository = mock(LoginCredentialRepository.class);
        var entity = mock(LoginCredentialEntity.class);
        var account = mock(AccountEntity.class);
        UUID uuid = UUID.randomUUID();
        when(repository.findForLogin("User123")).thenReturn(Optional.of(entity));
        when(entity.account()).thenReturn(account);
        when(account.id()).thenReturn(42L);
        when(account.uuid()).thenReturn(uuid.toString().toUpperCase(java.util.Locale.ROOT));
        when(account.isEligible()).thenReturn(false);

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
