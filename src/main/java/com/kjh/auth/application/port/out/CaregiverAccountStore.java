package com.kjh.auth.application.port.out;

import com.kjh.auth.application.port.in.dto.CaregiverSignupResult;
import com.kjh.auth.domain.model.Account;
import com.kjh.auth.domain.model.LoginId;
import com.kjh.auth.domain.model.Nickname;

public interface CaregiverAccountStore {
    CaregiverSignupResult save(Account account, LoginId loginId, Nickname nickname, String passwordHash);
}
