package com.kjh.auth.application.port.in.command;

import com.kjh.auth.application.port.in.dto.LoginCommand;
import com.kjh.auth.application.port.in.dto.LoginResult;

public interface LoginUseCase {
    void countRequest(String clientIp);

    LoginResult authenticate(LoginCommand command);
}
