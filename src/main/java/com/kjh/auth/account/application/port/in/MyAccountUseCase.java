package com.kjh.auth.account.application.port.in;

import com.kjh.auth.account.application.port.in.dto.MyAccountResult;

public interface MyAccountUseCase {
    MyAccountResult find(String accessToken);
}
