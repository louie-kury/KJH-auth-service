package com.kjh.auth.login.application.service;

import com.kjh.auth.login.application.port.out.CompletePendingProfilePort;
import com.kjh.auth.login.application.port.out.LoginCredentialLookup;
import com.kjh.auth.login.application.port.out.LoginCredentialLookup.Credential;
import com.kjh.auth.login.application.port.out.LoginPasswordVerifier;
import com.kjh.auth.common.application.port.out.PasswordHashPort;
import com.kjh.auth.account.domain.LoginId;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class LoginCredentialVerifierTest {
    private static final LoginId LOGIN_ID = new LoginId("TestUser");
    private static final String PASSWORD = " A caf\u00e9 test passphrase ";
    private static final String STORED_HASH = "test-stored-hash";
    private static final UUID ACCOUNT_UUID = UUID.fromString("12c23385-4df6-4beb-bef5-3985e245f4e4");

    private final LoginCredentialLookup lookup = mock(LoginCredentialLookup.class);
    private final LoginPasswordVerifier passwords = mock(LoginPasswordVerifier.class);
    private final PasswordHashPort hasher = mock(PasswordHashPort.class);
    private final CompletePendingProfilePort pendingProfiles = mock(CompletePendingProfilePort.class);
    private final LoginCredentialVerifier verifier = new LoginCredentialVerifier(lookup, passwords, hasher,
            pendingProfiles);

    @Test
    void verifiesAndRehashesWithTheSameNfcNormalizedPassword() {
        when(lookup.findByLoginId(LOGIN_ID)).thenReturn(Optional.of(credential(true)));
        when(passwords.matches(PASSWORD, STORED_HASH)).thenReturn(true);
        when(passwords.needsRehash(STORED_HASH)).thenReturn(true);
        when(hasher.hash(PASSWORD)).thenReturn("replacement-test-hash");

        assertThat(verifier.verify(LOGIN_ID, " A cafe\u0301 test passphrase ")).contains(
                new LoginCredentialVerifier.VerifiedCredentials(12, ACCOUNT_UUID, STORED_HASH, "replacement-test-hash"));
    }

    @Test
    void rejectsAbsentCredentialsThroughTheDummyVerificationPath() {
        when(lookup.findByLoginId(LOGIN_ID)).thenReturn(Optional.empty());

        assertThat(verifier.verify(LOGIN_ID, PASSWORD)).isEmpty();
        verify(passwords).matches(PASSWORD, null);
        verifyNoInteractions(hasher);
    }

    @Test
    void rejectsMismatchAndIneligibleAccountsWithoutRehashing() {
        when(lookup.findByLoginId(LOGIN_ID)).thenReturn(Optional.of(credential(true)));
        assertThat(verifier.verify(LOGIN_ID, PASSWORD)).isEmpty();

        when(lookup.findByLoginId(LOGIN_ID)).thenReturn(Optional.of(credential(false)));
        when(passwords.matches(PASSWORD, STORED_HASH)).thenReturn(true);
        when(pendingProfiles.completeIfPresent(12, ACCOUNT_UUID)).thenReturn(false);
        assertThat(verifier.verify(LOGIN_ID, PASSWORD)).isEmpty();

        verify(passwords, never()).needsRehash(STORED_HASH);
        verifyNoInteractions(hasher);
    }

    @Test
    void acceptsPendingAccountWhenProfileDataExists() {
        when(lookup.findByLoginId(LOGIN_ID)).thenReturn(Optional.of(credential(false)));
        when(passwords.matches(PASSWORD, STORED_HASH)).thenReturn(true);
        when(passwords.needsRehash(STORED_HASH)).thenReturn(false);
        when(pendingProfiles.completeIfPresent(12, ACCOUNT_UUID)).thenReturn(true);

        assertThat(verifier.verify(LOGIN_ID, PASSWORD)).contains(
                new LoginCredentialVerifier.VerifiedCredentials(12, ACCOUNT_UUID, STORED_HASH, null));
    }

    private static Credential credential(boolean eligible) {
        return new Credential(12, ACCOUNT_UUID, STORED_HASH, eligible);
    }
}
