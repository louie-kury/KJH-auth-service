package com.kjh.auth.application.port.out;

import com.kjh.auth.domain.model.Nickname;

public interface NicknameLookupPort {
    boolean exists(Nickname nickname);
}
