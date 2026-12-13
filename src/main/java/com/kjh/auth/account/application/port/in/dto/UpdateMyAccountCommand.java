package com.kjh.auth.account.application.port.in.dto;

import com.kjh.auth.signup.domain.CaregiverSignupFields;

/** Null means omitted internally; the HTTP boundary rejects explicit null. */
public record UpdateMyAccountCommand(String name, String phoneNumber, String address) {
    public UpdateMyAccountCommand {
        if (name == null && phoneNumber == null && address == null) {
            throw new IllegalArgumentException("No account changes supplied");
        }
        if (name != null) {
            name = CaregiverSignupFields.name(name);
        }
        if (phoneNumber != null) {
            phoneNumber = CaregiverSignupFields.phoneNumber(phoneNumber);
        }
        if (address != null) {
            address = CaregiverSignupFields.address(address);
        }
    }

    @Override
    public String toString() {
        return "UpdateMyAccountCommand[redacted]";
    }
}
