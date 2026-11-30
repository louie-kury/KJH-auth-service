package com.kjh.auth.adapter.out.mysql;

import com.kjh.auth.application.exception.EmailVerificationException;
import com.kjh.auth.domain.model.Email;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.simple.JdbcClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class EmailLookupAdapterTest {
    @Test
    void translatesDatabaseFailureToServiceUnavailableWithoutExposingDetails() {
        JdbcClient jdbc = mock(JdbcClient.class);
        when(jdbc.sql(anyString())).thenThrow(new DataAccessResourceFailureException("private database detail"));

        assertThatThrownBy(() -> new EmailLookupAdapter(jdbc).exists(new Email("user@example.test")))
                .isInstanceOfSatisfying(EmailVerificationException.class, exception -> {
                    assertThat(exception.error()).isEqualTo(EmailVerificationException.Error.SERVICE_UNAVAILABLE);
                    assertThat(exception.getMessage()).doesNotContain("private database detail");
                });
    }
}
