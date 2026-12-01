package com.kjh.auth.adapter.in.web.vo;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.Objects;

public final class SuccessResponseVo<T> {
    private final int code;
    private final T data;

    @JsonCreator(mode = JsonCreator.Mode.PROPERTIES)
    public SuccessResponseVo(@JsonProperty("code") int code, @JsonProperty("data") T data) {
        this.code = code;
        this.data = data;
    }

    @JsonProperty("code")
    public int code() {
        return code;
    }

    @JsonProperty("data")
    public T data() {
        return data;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) return true;
        if (!(other instanceof SuccessResponseVo<?> that)) return false;
        return code == that.code
                && Objects.equals(data, that.data);
    }

    @Override
    public int hashCode() {
        int result = code;
        return 31 * result + Objects.hashCode(data);
    }

    @Override
    public String toString() {
        return "SuccessResponseVo[code=" + code + ", data=" + data + "]";
    }
}
