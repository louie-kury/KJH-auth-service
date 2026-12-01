package com.kjh.auth.adapter.in.web.vo;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.Objects;

public final class CaregiverSignupResponseVo {
    private final String uuid;
    private final String loginId;
    private final String nickname;

    @JsonCreator(mode = JsonCreator.Mode.PROPERTIES)
    public CaregiverSignupResponseVo(
            @JsonProperty("uuid") String uuid,
            @JsonProperty("loginId") String loginId,
            @JsonProperty("nickname") String nickname) {
        this.uuid = uuid;
        this.loginId = loginId;
        this.nickname = nickname;
    }

    @JsonProperty("uuid")
    public String uuid() {
        return uuid;
    }

    @JsonProperty("loginId")
    public String loginId() {
        return loginId;
    }

    @JsonProperty("nickname")
    public String nickname() {
        return nickname;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) return true;
        if (!(other instanceof CaregiverSignupResponseVo that)) return false;
        return Objects.equals(uuid, that.uuid)
                && Objects.equals(loginId, that.loginId)
                && Objects.equals(nickname, that.nickname);
    }

    @Override
    public int hashCode() {
        int result = Objects.hashCode(uuid);
        result = 31 * result + Objects.hashCode(loginId);
        return 31 * result + Objects.hashCode(nickname);
    }

    @Override
    public String toString() {
        return "CaregiverSignupResponseVo[uuid=" + uuid + ", loginId=" + loginId + ", nickname=" + nickname + "]";
    }
}
