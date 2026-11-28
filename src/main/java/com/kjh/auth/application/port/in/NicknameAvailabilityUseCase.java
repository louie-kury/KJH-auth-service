package com.kjh.auth.application.port.in;

import com.kjh.auth.domain.model.Nickname;

public interface NicknameAvailabilityUseCase {
    boolean isAvailable(Nickname nickname);
}
