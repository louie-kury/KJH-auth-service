package com.kjh.auth.adapter.in.web.vo;

import com.kjh.auth.adapter.in.web.RequestFields;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.Map;
import java.util.Objects;

public final class EmailProofRevocationRequestVo {
    private final String emailVerificationProof;

    @JsonCreator(mode = JsonCreator.Mode.PROPERTIES)
    public EmailProofRevocationRequestVo(@JsonProperty("emailVerificationProof") String emailVerificationProof) {
        this.emailVerificationProof = emailVerificationProof;
    }

    public static EmailProofRevocationRequestVo from(Map<String, Object> body) {
        return new EmailProofRevocationRequestVo(RequestFields.text(body, "emailVerificationProof"));
    }

    @Override
    public String toString() {
        return "EmailProofRevocationRequestVo[]";
    }

    @JsonProperty("emailVerificationProof")
    public String emailVerificationProof() {
        return emailVerificationProof;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) return true;
        if (!(other instanceof EmailProofRevocationRequestVo that)) return false;
        return Objects.equals(emailVerificationProof, that.emailVerificationProof);
    }

    @Override
    public int hashCode() {
        return Objects.hashCode(emailVerificationProof);
    }
}
