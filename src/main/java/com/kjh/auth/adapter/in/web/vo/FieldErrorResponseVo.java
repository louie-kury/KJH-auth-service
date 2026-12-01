package com.kjh.auth.adapter.in.web.vo;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.Objects;

public final class FieldErrorResponseVo {
    private final String field;
    private final String message;

    @JsonCreator(mode = JsonCreator.Mode.PROPERTIES)
    public FieldErrorResponseVo(@JsonProperty("field") String field, @JsonProperty("message") String message) {
        this.field = field;
        this.message = message;
    }

    @JsonProperty("field")
    public String field() {
        return field;
    }

    @JsonProperty("message")
    public String message() {
        return message;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) return true;
        if (!(other instanceof FieldErrorResponseVo that)) return false;
        return Objects.equals(field, that.field)
                && Objects.equals(message, that.message);
    }

    @Override
    public int hashCode() {
        int result = Objects.hashCode(field);
        return 31 * result + Objects.hashCode(message);
    }

    @Override
    public String toString() {
        return "FieldErrorResponseVo[field=" + field + ", message=" + message + "]";
    }
}
