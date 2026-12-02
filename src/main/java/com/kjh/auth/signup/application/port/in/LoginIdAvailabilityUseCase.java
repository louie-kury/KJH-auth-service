package com.kjh.auth.signup.application.port.in;

import com.kjh.auth.account.domain.LoginId;

public interface LoginIdAvailabilityUseCase {
    boolean isAvailable(LoginId loginId);
}
