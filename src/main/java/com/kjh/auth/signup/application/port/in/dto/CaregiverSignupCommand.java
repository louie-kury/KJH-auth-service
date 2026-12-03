package com.kjh.auth.signup.application.port.in.dto;

import com.kjh.auth.account.domain.PasswordNormalization;
import com.kjh.auth.signup.domain.CaregiverSignupFields;
import com.kjh.auth.account.domain.Email;
import com.kjh.auth.account.domain.Gender;
import com.kjh.auth.account.domain.LoginId;
import com.kjh.auth.account.domain.Nickname;

import java.time.LocalDate;
import java.util.Objects;

public record CaregiverSignupCommand(
        LoginId loginId, String name, Nickname nickname, String password, String phoneNumber,
        Gender gender, LocalDate birthDate, String address, Email email, String emailVerificationProof) {

    public CaregiverSignupCommand {
        Objects.requireNonNull(loginId);
        Objects.requireNonNull(nickname);
        Objects.requireNonNull(gender);
        Objects.requireNonNull(email);
        name = CaregiverSignupFields.name(name);
        phoneNumber = CaregiverSignupFields.phoneNumber(phoneNumber);
        birthDate = CaregiverSignupFields.birthDate(birthDate);
        address = CaregiverSignupFields.address(address);
        password = CaregiverSignupFields.validatePassword(PasswordNormalization.normalize(password));
        if (CaregiverSignupFields.passwordMatchesLoginId(password, loginId)) {
            throw new IllegalArgumentException("Password matches login ID");
        }
    }

    @Override
    public String toString() {
        return "CaregiverSignupCommand[redacted]";
    }
}
