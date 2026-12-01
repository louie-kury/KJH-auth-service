package com.kjh.auth.adapter.in.web.vo;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;

public final class AvailabilityResponseVo {
    private final boolean available;

    @JsonCreator(mode = JsonCreator.Mode.PROPERTIES)
    public AvailabilityResponseVo(@JsonProperty("available") boolean available) {
        this.available = available;
    }

    @JsonProperty("available")
    public boolean available() {
        return available;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) return true;
        if (!(other instanceof AvailabilityResponseVo that)) return false;
        return available == that.available;
    }

    @Override
    public int hashCode() {
        return Boolean.hashCode(available);
    }

    @Override
    public String toString() {
        return "AvailabilityResponseVo[available=" + available + "]";
    }
}
