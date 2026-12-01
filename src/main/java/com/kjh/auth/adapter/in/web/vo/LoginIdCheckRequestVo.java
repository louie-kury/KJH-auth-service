package com.kjh.auth.adapter.in.web.vo;

import com.kjh.auth.adapter.in.web.RequestFields;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.Map;
import java.util.Objects;

public final class LoginIdCheckRequestVo {
    private final String loginId;

    @JsonCreator(mode = JsonCreator.Mode.PROPERTIES)
    public LoginIdCheckRequestVo(@JsonProperty("loginId") String loginId) {
        this.loginId = loginId;
    }

    public static LoginIdCheckRequestVo from(Map<String, Object> body) {
        return new LoginIdCheckRequestVo(RequestFields.text(body, "loginId"));
    }

    @JsonProperty("loginId")
    public String loginId() {
        return loginId;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) return true;
        if (!(other instanceof LoginIdCheckRequestVo that)) return false;
        return Objects.equals(loginId, that.loginId);
    }

    @Override
    public int hashCode() {
        return Objects.hashCode(loginId);
    }

    @Override
    public String toString() {
        return "LoginIdCheckRequestVo[loginId=" + loginId + "]";
    }
}
