package com.kjh.auth.adapter.out.mysql;

import com.kjh.auth.adapter.out.mysql.repository.AccountRepository;
import com.kjh.auth.adapter.out.mysql.repository.LoginCredentialRepository;

import com.kjh.auth.application.port.out.LoginCredentialCommit;
import com.kjh.auth.application.service.command.LoginCredentialVerifier.VerifiedCredentials;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionSystemException;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class MysqlLoginCredentialCommitTest {
    @Test
    void translatesTransactionCommitFailureToUnavailable() {
        var accounts = mock(AccountRepository.class);
        var credentials = mock(LoginCredentialRepository.class);
        var transactions = mock(PlatformTransactionManager.class);
        var status = new SimpleTransactionStatus();
        var failure = new TransactionSystemException("test commit failure");
        when(transactions.getTransaction(any(TransactionDefinition.class))).thenReturn(status);
        doThrow(failure).when(transactions).commit(status);
        var commit = new MysqlLoginCredentialCommit(accounts, credentials, transactions);

        assertThatThrownBy(() -> commit.commit(new VerifiedCredentials(42L, UUID.randomUUID(), "test-hash", null)))
                .isInstanceOf(LoginCredentialCommit.UnavailableException.class)
                .hasCause(failure);
    }
}
