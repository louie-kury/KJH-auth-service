package com.kjh.auth.signup.application.port.out;

import com.kjh.auth.account.domain.ProfileSetupStatus;
import com.kjh.auth.signup.application.port.in.dto.CaregiverSignupResult;

import java.util.List;
import java.util.Optional;
import java.util.function.UnaryOperator;

public interface ProfileSetupStore {
    Optional<String> findUuidByLoginId(String loginId);

    // The account lock covers the callback and state commit, including a bounded Member request.
    CaregiverSignupResult updateLocked(String uuid, UnaryOperator<Setup> operation);

    long pendingUpperId();

    List<PendingAccount> pendingAfter(long afterId, long upperId, int limit);

    record PendingAccount(long id, String uuid) {
    }

    record Setup(String uuid, String loginId, String email, String passwordHash, String nickname,
                 ProfileSetupStatus status, boolean active) {
        public Setup withProfile(String newNickname, ProfileSetupStatus newStatus) {
            return new Setup(uuid, loginId, email, passwordHash, newNickname, newStatus, active);
        }

        @Override
        public String toString() {
            return "Setup[redacted]";
        }
    }
}
