package com.kjh.auth.application.port.out;

import com.kjh.auth.application.port.in.dto.CaregiverSignupCommand;
import com.kjh.auth.application.port.in.dto.CaregiverSignupResult;

public interface CaregiverAccountStore {
    CaregiverSignupResult save(CaregiverSignupCommand command, String passwordHash);
}
