package com.kjh.auth.adapter.out.mysql;

import com.kjh.auth.adapter.out.mysql.repository.AccountRepository;
import com.kjh.auth.adapter.out.mysql.repository.LoginCredentialRepository;
import com.kjh.auth.adapter.out.mysql.repository.UserProfileRepository;

import com.kjh.auth.application.exception.LoginIdLookupUnavailableException;
import com.kjh.auth.application.exception.NicknameLookupUnavailableException;
import com.kjh.auth.domain.model.Email;
import com.kjh.auth.domain.model.LoginId;
import com.kjh.auth.domain.model.Nickname;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AvailabilityLookupAdapterTest {
    @Test
    void passesValuesToRepositoriesAndPreservesExistenceResults() {
        var accounts = mock(AccountRepository.class);
        var credentials = mock(LoginCredentialRepository.class);
        var profiles = mock(UserProfileRepository.class);
        when(accounts.existsByEmail("user@example.test")).thenReturn(true);
        when(credentials.existsByLoginId("User123")).thenReturn(true);
        when(profiles.existsByNickname("Nickname")).thenReturn(true);

        assertThat(new EmailLookupAdapter(accounts).exists(new Email("USER@example.test"))).isTrue();
        assertThat(new LoginIdLookupAdapter(credentials).exists(new LoginId("User123"))).isTrue();
        assertThat(new NicknameLookupAdapter(profiles).exists(new Nickname("Nickname"))).isTrue();
        assertThat(new EmailLookupAdapter(accounts).exists(new Email("missing@example.test"))).isFalse();
        assertThat(new LoginIdLookupAdapter(credentials).exists(new LoginId("Missing"))).isFalse();
        assertThat(new NicknameLookupAdapter(profiles).exists(new Nickname("Missing"))).isFalse();
    }

    @Test
    void translatesLoginIdAndNicknameRepositoryFailures() {
        var credentials = mock(LoginCredentialRepository.class);
        var profiles = mock(UserProfileRepository.class);
        var failure = new DataAccessResourceFailureException("private database detail");
        when(credentials.existsByLoginId("User123")).thenThrow(failure);
        when(profiles.existsByNickname("Nickname")).thenThrow(failure);

        assertThatThrownBy(() -> new LoginIdLookupAdapter(credentials).exists(new LoginId("User123")))
                .isInstanceOf(LoginIdLookupUnavailableException.class);
        assertThatThrownBy(() -> new NicknameLookupAdapter(profiles).exists(new Nickname("Nickname")))
                .isInstanceOf(NicknameLookupUnavailableException.class);
    }
}
