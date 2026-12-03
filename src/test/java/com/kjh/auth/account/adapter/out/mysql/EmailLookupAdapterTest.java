package com.kjh.auth.account.adapter.out.mysql;

import com.kjh.auth.signup.application.exception.EmailVerificationException;
import com.kjh.auth.account.domain.Email;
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
