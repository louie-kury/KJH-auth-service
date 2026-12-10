package com.kjh.auth.signup.application.port.out;

import com.kjh.auth.account.domain.Email;

public interface EmailLookupPort {
    boolean exists(Email email);
}
