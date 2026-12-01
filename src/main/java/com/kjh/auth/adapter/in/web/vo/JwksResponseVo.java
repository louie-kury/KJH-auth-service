package com.kjh.auth.adapter.in.web.vo;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;
import java.util.Map;
import java.util.Objects;

public final class JwksResponseVo {
    private final List<Map<String, Object>> keys;

    @JsonCreator(mode = JsonCreator.Mode.PROPERTIES)
    public JwksResponseVo(@JsonProperty("keys") List<Map<String, Object>> keys) {
        this.keys = keys;
    }

    @JsonProperty("keys")
    public List<Map<String, Object>> keys() {
        return keys;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) return true;
        if (!(other instanceof JwksResponseVo that)) return false;
        return Objects.equals(keys, that.keys);
    }

    @Override
    public int hashCode() {
        return Objects.hashCode(keys);
    }

    @Override
    public String toString() {
        return "JwksResponseVo[keys=" + keys + "]";
    }
}
