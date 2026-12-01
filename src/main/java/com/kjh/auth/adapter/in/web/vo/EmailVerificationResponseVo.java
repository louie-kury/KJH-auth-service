package com.kjh.auth.adapter.in.web.vo;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.Objects;

public final class EmailVerificationResponseVo {
    private final String emailVerificationProof;

    @JsonCreator(mode = JsonCreator.Mode.PROPERTIES)
    public EmailVerificationResponseVo(@JsonProperty("emailVerificationProof") String emailVerificationProof) {
        this.emailVerificationProof = emailVerificationProof;
    }

    @Override
    public String toString() {
        return "EmailVerificationResponseVo[]";
    }

    @JsonProperty("emailVerificationProof")
    public String emailVerificationProof() {
        return emailVerificationProof;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) return true;
        if (!(other instanceof EmailVerificationResponseVo that)) return false;
        return Objects.equals(emailVerificationProof, that.emailVerificationProof);
    }

    @Override
    public int hashCode() {
        return Objects.hashCode(emailVerificationProof);
    }
}
