package com.kjh.auth.signup.application.port.in.dto;

import com.kjh.auth.account.domain.ProfileSetupStatus;

public record CaregiverSignupResult(String uuid, String loginId, String nickname, ProfileSetupStatus profileSetupStatus) {
    public CaregiverSignupResult(String uuid, String loginId, String nickname) {
        this(uuid, loginId, nickname, ProfileSetupStatus.COMPLETED);
    }
}
