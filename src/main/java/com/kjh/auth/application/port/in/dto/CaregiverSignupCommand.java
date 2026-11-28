package com.kjh.auth.application.port.in.dto;

import com.kjh.auth.domain.model.CaregiverSignupFields;
import com.kjh.auth.domain.model.Email;
import com.kjh.auth.domain.model.Gender;
import com.kjh.auth.domain.model.LoginId;
import com.kjh.auth.domain.model.Nickname;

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
        password = CaregiverSignupFields.validatePassword(CaregiverSignupFields.normalizePassword(password));
        if (CaregiverSignupFields.passwordMatchesLoginId(password, loginId)) {
            throw new IllegalArgumentException("Password matches login ID");
        }
    }

    @Override
    public String toString() {
        return "CaregiverSignupCommand[redacted]";
    }
}
