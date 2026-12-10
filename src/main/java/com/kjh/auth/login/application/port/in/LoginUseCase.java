package com.kjh.auth.login.application.port.in;

import com.kjh.auth.login.application.port.in.dto.LoginCommand;
import com.kjh.auth.login.application.port.in.dto.LoginResult;

public interface LoginUseCase {
    LoginResult authenticate(LoginCommand command);
}
