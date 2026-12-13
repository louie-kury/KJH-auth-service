package com.kjh.auth.account.application.port.in;

import com.kjh.auth.account.application.port.in.dto.MyAccountResult;
import com.kjh.auth.account.application.port.in.dto.UpdateMyAccountCommand;

public interface MyAccountUseCase {
    MyAccountResult find(String accessToken);

    MyAccountResult update(String accessToken, UpdateMyAccountCommand command);
}
