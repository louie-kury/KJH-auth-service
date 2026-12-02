package com.kjh.auth.signup.application.port.out;

import com.kjh.auth.account.domain.Nickname;

public interface NicknameLookupPort {
    boolean exists(Nickname nickname);
}
