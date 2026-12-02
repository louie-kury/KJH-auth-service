package com.kjh.auth.login.application.port.in;

import com.kjh.auth.login.application.port.in.dto.LoginCommand;
import com.kjh.auth.login.application.port.in.dto.LoginResult;

public interface LoginUseCase {
    void countRequest(String clientIp);

    LoginResult authenticate(LoginCommand command);
}
