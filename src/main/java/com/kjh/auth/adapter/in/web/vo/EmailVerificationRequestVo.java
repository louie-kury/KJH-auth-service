package com.kjh.auth.adapter.in.web.vo;

import com.kjh.auth.adapter.in.web.RequestFields;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.Map;
import java.util.Objects;

public final class EmailVerificationRequestVo {
    private final String email;
    private final String code;

    @JsonCreator(mode = JsonCreator.Mode.PROPERTIES)
    public EmailVerificationRequestVo(@JsonProperty("email") String email, @JsonProperty("code") String code) {
        this.email = email;
        this.code = code;
    }

    public static EmailVerificationRequestVo from(Map<String, Object> body) {
        return new EmailVerificationRequestVo(RequestFields.text(body, "email"),
                RequestFields.text(body, "code"));
    }

    @Override
    public String toString() {
        return "EmailVerificationRequestVo[]";
    }

    @JsonProperty("email")
    public String email() {
        return email;
    }

    @JsonProperty("code")
    public String code() {
        return code;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) return true;
        if (!(other instanceof EmailVerificationRequestVo that)) return false;
        return Objects.equals(email, that.email)
                && Objects.equals(code, that.code);
    }

    @Override
    public int hashCode() {
        int result = Objects.hashCode(email);
        return 31 * result + Objects.hashCode(code);
    }
}
