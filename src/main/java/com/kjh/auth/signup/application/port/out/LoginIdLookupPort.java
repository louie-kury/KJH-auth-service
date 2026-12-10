package com.kjh.auth.signup.application.port.out;

import com.kjh.auth.account.domain.LoginId;

public interface LoginIdLookupPort {
    boolean exists(LoginId loginId);
}
