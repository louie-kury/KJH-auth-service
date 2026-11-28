package com.kjh.auth.application.port.out;

import com.kjh.auth.domain.model.LoginId;

public interface LoginIdLookupPort {
    boolean exists(LoginId loginId);
}
