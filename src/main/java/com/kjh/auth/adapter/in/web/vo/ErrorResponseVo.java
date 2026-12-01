package com.kjh.auth.adapter.in.web.vo;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;
import java.util.Objects;

@JsonInclude(JsonInclude.Include.NON_NULL)
public final class ErrorResponseVo {
    private final int code;
    private final String errorCode;
    private final String message;
    private final List<FieldErrorResponseVo> details;

    @JsonCreator(mode = JsonCreator.Mode.PROPERTIES)
    public ErrorResponseVo(
            @JsonProperty("code") int code,
            @JsonProperty("errorCode") String errorCode,
            @JsonProperty("message") String message,
            @JsonProperty("details") List<FieldErrorResponseVo> details) {
        this.code = code;
        this.errorCode = errorCode;
        this.message = message;
        this.details = details;
    }

    @JsonProperty("code")
    public int code() {
        return code;
    }

    @JsonProperty("errorCode")
    public String errorCode() {
        return errorCode;
    }

    @JsonProperty("message")
    public String message() {
        return message;
    }

    @JsonProperty("details")
    public List<FieldErrorResponseVo> details() {
        return details;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) return true;
        if (!(other instanceof ErrorResponseVo that)) return false;
        return code == that.code
                && Objects.equals(errorCode, that.errorCode)
                && Objects.equals(message, that.message)
                && Objects.equals(details, that.details);
    }

    @Override
    public int hashCode() {
        int result = code;
        result = 31 * result + Objects.hashCode(errorCode);
        result = 31 * result + Objects.hashCode(message);
        return 31 * result + Objects.hashCode(details);
    }

    @Override
    public String toString() {
        return "ErrorResponseVo[code=" + code + ", errorCode=" + errorCode + ", message=" + message + ", details=" + details + "]";
    }
}
