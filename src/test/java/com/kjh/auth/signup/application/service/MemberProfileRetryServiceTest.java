package com.kjh.auth.signup.application.service;

import com.kjh.auth.account.domain.ProfileSetupStatus;
import com.kjh.auth.login.application.port.out.LoginPasswordVerifier;
import com.kjh.auth.signup.application.port.in.RetryMemberProfilesUseCase.RetryBatch;
import com.kjh.auth.signup.application.port.in.dto.CaregiverSignupResult;
import com.kjh.auth.signup.application.port.out.MemberProfilePort;
import com.kjh.auth.signup.application.port.out.ProfileSetupStore;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.UnaryOperator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class MemberProfileRetryServiceTest {
    @Test
    void revisitsOldFailuresEvenWhenNewPendingAccountsArriveOnEveryBatch() {
        var store = new GrowingStore();
        Map<String, Integer> attempts = new HashMap<>();
        MemberProfilePort member = (uuid, nickname) -> {
            attempts.merge(uuid, 1, Integer::sum);
            return ProfileSetupStatus.PENDING;
        };
        var service = new MemberProfileSetupService(store, member, mock(LoginPasswordVerifier.class));
        RetryBatch cursor = new RetryBatch(0, 0, 0);

        for (int batch = 0; batch < 10; batch++) {
            cursor = service.retryAfter(cursor.nextId(), cursor.upperId(), 2);
        }

        assertThat(store.accounts).hasSize(21);
        assertThat(attempts.get("account-1")).isEqualTo(4);
        assertThat(attempts.get("account-2")).isGreaterThan(1);
    }

    @Test
    void restartsAtTheBeginningWhenTheFixedUpperBoundIsReachedWithAFullBatch() {
        var store = new GrowingStore();
        store.accounts.add(new ProfileSetupStore.PendingAccount(2, "account-2"));
        var service = new MemberProfileSetupService(store, (uuid, nickname) -> ProfileSetupStatus.PENDING,
                mock(LoginPasswordVerifier.class));
        var first = service.retryAfter(0, 0, 2);
        assertThat(first).isEqualTo(new RetryBatch(0, 0, 0));
        assertThat(store.accounts).hasSize(4);
        var second = service.retryAfter(first.nextId(), first.upperId(), 2);
        assertThat(second.upperId()).isEqualTo(4);
        assertThat(second.nextId()).isEqualTo(2);
    }

    private static final class GrowingStore implements ProfileSetupStore {
        private final List<PendingAccount> accounts = new ArrayList<>(List.of(new PendingAccount(1, "account-1")));

        @Override
        public Optional<String> findUuidByLoginId(String loginId) {
            return Optional.empty();
        }

        @Override
        public CaregiverSignupResult updateLocked(String uuid, UnaryOperator<Setup> operation) {
            var setup = new Setup(uuid, "User123", "user@example.test", "unused", "Original",
                    ProfileSetupStatus.PENDING, true);
            var updated = operation.apply(setup);
            return new CaregiverSignupResult(uuid, "User123", updated.nickname(), updated.status());
        }

        @Override
        public long pendingUpperId() {
            return accounts.get(accounts.size() - 1).id();
        }

        @Override
        public List<PendingAccount> pendingAfter(long afterId, long upperId, int limit) {
            // Simulate concurrent arrivals after the sweep's upper bound has been captured.
            for (int i = 0; i < 2; i++) {
                long id = accounts.size() + 1L;
                accounts.add(new PendingAccount(id, "account-" + id));
            }
            return accounts.stream().filter(account -> account.id() > afterId && account.id() <= upperId)
                    .limit(limit).toList();
        }
    }
}
