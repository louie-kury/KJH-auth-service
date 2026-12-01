package com.kjh.auth.adapter.in.web.vo;

import com.kjh.auth.adapter.in.web.RequestFields;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.Map;
import java.util.Objects;

public final class EmailCodeRequestVo {
    private final String email;

    @JsonCreator(mode = JsonCreator.Mode.PROPERTIES)
    public EmailCodeRequestVo(@JsonProperty("email") String email) {
        this.email = email;
    }

    public static EmailCodeRequestVo from(Map<String, Object> body) {
        return new EmailCodeRequestVo(RequestFields.text(body, "email"));
    }

    @JsonProperty("email")
    public String email() {
        return email;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) return true;
        if (!(other instanceof EmailCodeRequestVo that)) return false;
        return Objects.equals(email, that.email);
    }

    @Override
    public int hashCode() {
        return Objects.hashCode(email);
    }

    @Override
    public String toString() {
        return "EmailCodeRequestVo[email=" + email + "]";
    }
}
