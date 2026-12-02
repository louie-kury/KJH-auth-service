package com.kjh.auth.signup.application.service;

import com.kjh.auth.signup.application.port.in.LoginIdAvailabilityUseCase;
import com.kjh.auth.signup.application.port.out.LoginIdLookupPort;
import com.kjh.auth.account.domain.LoginId;

public final class LoginIdAvailabilityService implements LoginIdAvailabilityUseCase {
    private final LoginIdLookupPort lookup;

    public LoginIdAvailabilityService(LoginIdLookupPort lookup) {
        this.lookup = lookup;
    }

    @Override
    public boolean isAvailable(LoginId loginId) {
        return !lookup.exists(loginId);
    }
}
