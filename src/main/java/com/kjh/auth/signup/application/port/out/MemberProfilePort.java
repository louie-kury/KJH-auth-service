package com.kjh.auth.signup.application.port.out;

import com.kjh.auth.account.domain.ProfileSetupStatus;

public interface MemberProfilePort {
    // loginId is null for social accounts; Member then uses the account UUID as the handle.
    ProfileSetupStatus create(String accountUuid, String nickname, String loginId);

    default boolean profileExists(String accountUuid) {
        return false;
    }
}
