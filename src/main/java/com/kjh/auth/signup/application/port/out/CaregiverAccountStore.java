package com.kjh.auth.signup.application.port.out;

import com.kjh.auth.signup.application.port.in.dto.CaregiverSignupResult;
import com.kjh.auth.account.domain.Account;
import com.kjh.auth.account.domain.LoginId;
import com.kjh.auth.account.domain.Nickname;

public interface CaregiverAccountStore {
    CaregiverSignupResult save(Account account, LoginId loginId, Nickname nickname, String passwordHash);
}
