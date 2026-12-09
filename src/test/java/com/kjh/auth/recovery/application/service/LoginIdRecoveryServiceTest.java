package com.kjh.auth.recovery.application.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.kjh.auth.account.domain.Email;
import com.kjh.auth.recovery.application.exception.LoginIdRecoveryException;
import com.kjh.auth.recovery.application.exception.LoginIdRecoveryException.Error;
import com.kjh.auth.recovery.application.port.out.LoginIdEmailSender;
import com.kjh.auth.recovery.application.port.out.RecoveryAccountLookup;
import com.kjh.auth.recovery.application.port.out.RecoveryRequestLimiter;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class LoginIdRecoveryServiceTest {
    private final RecoveryAccountLookup accounts = mock(RecoveryAccountLookup.class);
    private final LoginIdEmailSender sender = mock(LoginIdEmailSender.class);
    private final RecoveryRequestLimiter limiter = mock(RecoveryRequestLimiter.class);
    private final LoginIdRecoveryService service = new LoginIdRecoveryService(accounts, sender, limiter);
    private final Email email = new Email("guardian@example.com");

    @Test
    void countsGlobalRequestsWithoutAccountLookup() {
        service.countRequest();
        verify(limiter).countGlobalRequest();
        verifyNoInteractions(accounts, sender);
    }

    @Test
    void sendsLoginIdToNormalizedEmailAfterLimiting() {
        when(accounts.findLoginId(email)).thenReturn(Optional.of("guardian"));
        service.recover(new Email(" Guardian@Example.com "));
        var order = inOrder(limiter, accounts, sender);
        order.verify(limiter).countEmailRequest(email);
        order.verify(accounts).findLoginId(email);
        order.verify(sender).send(email, "guardian");
    }

    @Test
    void missingOrIneligibleAccountStillCountsButSendsNothing() {
        when(accounts.findLoginId(email)).thenReturn(Optional.empty());
        service.recover(email);
        verify(limiter).countEmailRequest(email);
        verifyNoInteractions(sender);
    }

    @Test
    void deliveryFailureKeepsAcceptance() {
        when(accounts.findLoginId(email)).thenReturn(Optional.of("guardian"));
        doThrow(new LoginIdRecoveryException(Error.SERVICE_UNAVAILABLE, 0)).when(sender).send(email, "guardian");
        assertDoesNotThrow(() -> service.recover(email));
        verify(sender, times(1)).send(email, "guardian");
    }

    @Test
    void limitedRequestNeverLooksUpOrSends() {
        doThrow(new LoginIdRecoveryException(Error.RATE_LIMITED, 60)).when(limiter).countEmailRequest(email);
        assertThrows(LoginIdRecoveryException.class, () -> service.recover(email));
        verifyNoInteractions(accounts, sender);
    }

    @Test
    void lookupFailureIsNotTreatedAsMissingAccount() {
        when(accounts.findLoginId(email)).thenThrow(new LoginIdRecoveryException(Error.SERVICE_UNAVAILABLE, 0));
        assertThrows(LoginIdRecoveryException.class, () -> service.recover(email));
        verifyNoInteractions(sender);
    }
}
