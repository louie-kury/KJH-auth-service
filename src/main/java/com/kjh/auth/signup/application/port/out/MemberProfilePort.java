package com.kjh.auth.signup.application.port.out;

import com.kjh.auth.account.domain.ProfileSetupStatus;

public interface MemberProfilePort {
    ProfileSetupStatus create(String accountUuid, String nickname);

    default boolean profileExists(String accountUuid) {
        return false;
    }
}
