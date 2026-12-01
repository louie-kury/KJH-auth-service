package com.kjh.auth.adapter.out.mysql;

import com.kjh.auth.adapter.out.mysql.repository.AccountRepository;

import com.kjh.auth.application.exception.EmailVerificationException;
import com.kjh.auth.domain.model.Email;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class EmailLookupAdapterTest {
    @Test
    void translatesDatabaseFailureToServiceUnavailableWithoutExposingDetails() {
        AccountRepository accounts = mock(AccountRepository.class);
        when(accounts.existsByEmail("user@example.test"))
                .thenThrow(new DataAccessResourceFailureException("private database detail"));

        assertThatThrownBy(() -> new EmailLookupAdapter(accounts).exists(new Email("user@example.test")))
                .isInstanceOfSatisfying(EmailVerificationException.class, exception -> {
                    assertThat(exception.error()).isEqualTo(EmailVerificationException.Error.SERVICE_UNAVAILABLE);
                    assertThat(exception.getMessage()).doesNotContain("private database detail");
                });
    }
}
