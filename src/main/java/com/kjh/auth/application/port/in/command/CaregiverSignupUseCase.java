package com.kjh.auth.application.port.in.command;

import com.kjh.auth.application.port.in.dto.CaregiverSignupCommand;
import com.kjh.auth.application.port.in.dto.CaregiverSignupResult;

public interface CaregiverSignupUseCase {
    CaregiverSignupResult signup(CaregiverSignupCommand command);
}
