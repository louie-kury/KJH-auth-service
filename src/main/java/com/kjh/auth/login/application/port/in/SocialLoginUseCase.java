package com.kjh.auth.login.application.port.in;

import com.kjh.auth.login.application.port.in.dto.LoginResult;
import com.kjh.auth.login.application.port.in.dto.SocialLoginCommand;

public interface SocialLoginUseCase {
    LoginResult authenticate(SocialLoginCommand command);
}
