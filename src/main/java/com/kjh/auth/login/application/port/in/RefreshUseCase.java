package com.kjh.auth.login.application.port.in;

import com.kjh.auth.login.application.port.in.dto.RefreshResult;

public interface RefreshUseCase {
    RefreshResult refresh(String refreshToken);
}
