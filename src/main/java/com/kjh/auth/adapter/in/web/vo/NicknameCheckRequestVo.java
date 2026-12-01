package com.kjh.auth.adapter.in.web.vo;

import com.kjh.auth.adapter.in.web.RequestFields;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.Map;
import java.util.Objects;

public final class NicknameCheckRequestVo {
    private final String nickname;

    @JsonCreator(mode = JsonCreator.Mode.PROPERTIES)
    public NicknameCheckRequestVo(@JsonProperty("nickname") String nickname) {
        this.nickname = nickname;
    }

    public static NicknameCheckRequestVo from(Map<String, Object> body) {
        return new NicknameCheckRequestVo(RequestFields.text(body, "nickname"));
    }

    @JsonProperty("nickname")
    public String nickname() {
        return nickname;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) return true;
        if (!(other instanceof NicknameCheckRequestVo that)) return false;
        return Objects.equals(nickname, that.nickname);
    }

    @Override
    public int hashCode() {
        return Objects.hashCode(nickname);
    }

    @Override
    public String toString() {
        return "NicknameCheckRequestVo[nickname=" + nickname + "]";
    }
}
