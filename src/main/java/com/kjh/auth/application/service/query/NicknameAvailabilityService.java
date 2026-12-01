package com.kjh.auth.application.service.query;

import com.kjh.auth.application.port.in.query.NicknameAvailabilityUseCase;
import com.kjh.auth.application.port.out.NicknameLookupPort;
import com.kjh.auth.domain.model.Nickname;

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
