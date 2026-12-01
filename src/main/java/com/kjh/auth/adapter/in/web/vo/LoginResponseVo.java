package com.kjh.auth.adapter.in.web.vo;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.Objects;

public final class LoginResponseVo {
    private final String accessToken;
    private final String refreshToken;

    @JsonCreator(mode = JsonCreator.Mode.PROPERTIES)
    public LoginResponseVo(
            @JsonProperty("accessToken") String accessToken,
            @JsonProperty("refreshToken") String refreshToken) {
        this.accessToken = accessToken;
        this.refreshToken = refreshToken;
    }

    @Override
    public String toString() {
        return "LoginResponseVo[]";
    }

    @JsonProperty("accessToken")
    public String accessToken() {
        return accessToken;
    }

    @JsonProperty("refreshToken")
    public String refreshToken() {
        return refreshToken;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) return true;
        if (!(other instanceof LoginResponseVo that)) return false;
        return Objects.equals(accessToken, that.accessToken)
                && Objects.equals(refreshToken, that.refreshToken);
    }

    @Override
    public int hashCode() {
        int result = Objects.hashCode(accessToken);
        return 31 * result + Objects.hashCode(refreshToken);
    }
}
