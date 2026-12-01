package com.kjh.auth.adapter.in.web;

import java.util.Map;

public final class RequestFields {
    private RequestFields() {}

    public static String text(Map<String, Object> body, String name) {
        return body.get(name) instanceof String value ? value : null;
    }
}
