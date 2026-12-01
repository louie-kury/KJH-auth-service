package com.kjh.auth.adapter.out.mysql;

import com.kjh.auth.adapter.out.mysql.entity.AccountEntity;
import com.kjh.auth.adapter.out.mysql.entity.LoginCredentialEntity;
import com.kjh.auth.adapter.out.mysql.entity.UserProfileEntity;
import com.kjh.auth.adapter.out.mysql.repository.AccountRepository;
import com.kjh.auth.adapter.out.mysql.repository.LoginCredentialRepository;
import com.kjh.auth.adapter.out.mysql.repository.UserProfileRepository;

import com.kjh.auth.application.exception.CaregiverSignupException;
import com.kjh.auth.application.exception.CaregiverSignupException.Error;
import com.kjh.auth.domain.model.Account;
import com.kjh.auth.domain.model.Email;
import com.kjh.auth.domain.model.Gender;
import com.kjh.auth.domain.model.LoginId;
import com.kjh.auth.domain.model.Nickname;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionSystemException;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.sql.SQLException;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class CaregiverAccountStoreAdapterTest {
    private static final LoginId LOGIN_ID = new LoginId("User123");
    private static final Nickname NICKNAME = new Nickname("Nickname");

    private final AccountRepository accounts = mock(AccountRepository.class);
    private final LoginCredentialRepository credentials = mock(LoginCredentialRepository.class);
    private final UserProfileRepository profiles = mock(UserProfileRepository.class);
    private final PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
    private final SimpleTransactionStatus status = new SimpleTransactionStatus();

    private CaregiverAccountStoreAdapter store() {
        when(transactions.getTransaction(any(TransactionDefinition.class))).thenAnswer(invocation -> {
            TransactionDefinition definition = invocation.getArgument(0);
            assertThat(definition.getPropagationBehavior()).isEqualTo(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            return status;
        });
        when(accounts.save(any(AccountEntity.class))).thenAnswer(invocation -> invocation.getArgument(0));
        return new CaregiverAccountStoreAdapter(accounts, credentials, profiles, transactions);
    }

    @Test
    void returnsOnlyAfterAllWritesAndTransactionCommit() {
        var account = newAccount();
        var result = store().save(account, LOGIN_ID, NICKNAME, "test-password-hash");

        var order = inOrder(accounts, credentials, profiles, transactions);
        order.verify(accounts).save(any(AccountEntity.class));
        order.verify(credentials).save(any(LoginCredentialEntity.class));
        order.verify(profiles).save(any(UserProfileEntity.class));
        order.verify(transactions).commit(status);
        assertThat(result.uuid()).isEqualTo(account.uuid().toString());
        assertThat(result.loginId()).isEqualTo(LOGIN_ID.value());
        assertThat(result.nickname()).isEqualTo(NICKNAME.value());
    }

    @Test
    void translatesFailureFromCommitInsteadOfReturningSignupSuccess() {
        doThrow(new TransactionSystemException("test commit failure")).when(transactions).commit(status);

        assertThatThrownBy(() -> store().save(newAccount(), LOGIN_ID, NICKNAME, "test-password-hash"))
                .isInstanceOfSatisfying(CaregiverSignupException.class,
                        exception -> assertThat(exception.error()).isEqualTo(Error.SERVICE_UNAVAILABLE));
    }

    @ParameterizedTest
    @CsvSource({
            "uk_account_email, EMAIL_ALREADY_EXISTS",
            "uk_login_id, LOGIN_ID_ALREADY_EXISTS",
            "uk_profile_nickname, NICKNAME_ALREADY_EXISTS"
    })
    void translatesDuplicateConstraintEvenWhenReportedByCommit(String key, Error expected) {
        var duplicate = new SQLException("Duplicate entry 'test' for key 'svc_identity." + key + "'", "23000", 1062);
        doThrow(new TransactionSystemException("test commit failure", duplicate)).when(transactions).commit(status);

        assertThatThrownBy(() -> store().save(newAccount(), LOGIN_ID, NICKNAME, "test-password-hash"))
                .isInstanceOfSatisfying(CaregiverSignupException.class,
                        exception -> assertThat(exception.error()).isEqualTo(expected));
    }

    private static Account newAccount() {
        return Account.newCaregiver(new Email("user@example.test"), "홍길동", "01012345678",
                Gender.UNKNOWN, LocalDate.of(2000, 1, 1), "Test Address");
    }
}
