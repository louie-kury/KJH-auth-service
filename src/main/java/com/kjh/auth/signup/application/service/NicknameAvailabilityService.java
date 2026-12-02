package com.kjh.auth.signup.application.service;

import com.kjh.auth.signup.application.port.in.NicknameAvailabilityUseCase;
import com.kjh.auth.signup.application.port.out.NicknameLookupPort;
import com.kjh.auth.account.domain.Nickname;

public final class NicknameAvailabilityService implements NicknameAvailabilityUseCase {
    private final NicknameLookupPort lookup;

    public NicknameAvailabilityService(NicknameLookupPort lookup) {
        this.lookup = lookup;
    }

    @Override
    public boolean isAvailable(Nickname nickname) {
        return !lookup.exists(nickname);
    }
}
