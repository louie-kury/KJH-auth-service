package com.kjh.auth.application.service;

import com.kjh.auth.application.port.in.LoginIdAvailabilityUseCase;
import com.kjh.auth.application.port.out.LoginIdLookupPort;
import com.kjh.auth.domain.model.LoginId;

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
