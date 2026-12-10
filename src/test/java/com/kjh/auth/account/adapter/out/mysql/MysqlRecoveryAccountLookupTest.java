package com.kjh.auth.account.adapter.out.mysql;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.kjh.auth.account.domain.Email;
import com.kjh.auth.recovery.application.exception.LoginIdRecoveryException;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;

class MysqlRecoveryAccountLookupTest {
    private final LoginCredentialRepository credentials = mock(LoginCredentialRepository.class);
    private final MysqlRecoveryAccountLookup lookup = new MysqlRecoveryAccountLookup(credentials);

    @Test
    void queriesNormalizedEmailAndPreservesMissingResult() {
        when(credentials.findRecoverableLoginId("guardian@example.com")).thenReturn(Optional.of("guardian"));
        assertEquals(Optional.of("guardian"), lookup.findLoginId(new Email(" Guardian@Example.com ")));
        when(credentials.findRecoverableLoginId("guardian@example.com")).thenReturn(Optional.empty());
        assertEquals(Optional.empty(), lookup.findLoginId(new Email("guardian@example.com")));
    }

    @Test
    void databaseFailureIsNotAbsence() {
        var cause = new DataAccessResourceFailureException("test failure");
        when(credentials.findRecoverableLoginId(anyString())).thenThrow(cause);
        var error = assertThrows(LoginIdRecoveryException.class,
                () -> lookup.findLoginId(new Email("guardian@example.com")));
        assertSame(cause, error.getCause());
        assertEquals(LoginIdRecoveryException.Error.SERVICE_UNAVAILABLE, error.error());
    }
}
