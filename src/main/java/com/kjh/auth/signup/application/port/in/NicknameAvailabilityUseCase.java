package com.kjh.auth.signup.application.port.in;

import com.kjh.auth.account.domain.Nickname;

public interface NicknameAvailabilityUseCase {
    boolean isAvailable(Nickname nickname);
}
