package com.kjh.auth.application.port.in;

import com.kjh.auth.domain.model.LoginId;

public interface LoginIdAvailabilityUseCase {
    boolean isAvailable(LoginId loginId);
}
