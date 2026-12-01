package com.kjh.auth.adapter.in.web.vo;

import com.kjh.auth.adapter.in.web.RequestFields;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.Map;
import java.util.Objects;

public final class LoginRequestVo {
    private final String loginId;
    private final String password;

    @JsonCreator(mode = JsonCreator.Mode.PROPERTIES)
    public LoginRequestVo(@JsonProperty("loginId") String loginId, @JsonProperty("password") String password) {
        this.loginId = loginId;
        this.password = password;
    }

    public static LoginRequestVo from(Map<String, Object> body) {
        return new LoginRequestVo(RequestFields.text(body, "loginId"),
                RequestFields.text(body, "password"));
    }

    @Override
    public String toString() {
        return "LoginRequestVo[]";
    }

    @JsonProperty("loginId")
    public String loginId() {
        return loginId;
    }

    @JsonProperty("password")
    public String password() {
        return password;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) return true;
        if (!(other instanceof LoginRequestVo that)) return false;
        return Objects.equals(loginId, that.loginId)
                && Objects.equals(password, that.password);
    }

    @Override
    public int hashCode() {
        int result = Objects.hashCode(loginId);
        return 31 * result + Objects.hashCode(password);
    }
}
