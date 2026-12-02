package com.kjh.auth.signup.application.port.in;

import com.kjh.auth.signup.application.port.in.dto.CaregiverSignupCommand;
import com.kjh.auth.signup.application.port.in.dto.CaregiverSignupResult;

public interface CaregiverSignupUseCase {
    CaregiverSignupResult signup(CaregiverSignupCommand command);
}
