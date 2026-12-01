package com.kjh.auth.adapter.in.web;

import com.kjh.auth.adapter.in.web.exception.RequestBodyTooLargeException;
import com.kjh.auth.adapter.in.web.exception.UnsupportedBodyException;
import com.kjh.auth.adapter.in.web.exception.ValidationException;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.InvalidMediaTypeException;
import org.springframework.http.MediaType;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.ObjectReader;

import java.io.IOException;
import java.util.Map;
import java.util.function.Function;

public final class JsonObjectBodyReader {
    private static final int MAX_BODY_BYTES = 16 * 1024;

    private final ObjectReader reader;

    public JsonObjectBodyReader(ObjectMapper json) {
        reader = json.readerFor(new TypeReference<Map<String, Object>>() {})
                .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
    }

    public <T> T read(HttpServletRequest request, Function<Map<String, Object>, T> toVo) {
        return toVo.apply(read(request));
    }

    public Map<String, Object> read(HttpServletRequest request) {
        if (!isJson(request.getContentType())) {
            throw new UnsupportedBodyException();
        }
        if (request.getContentLengthLong() > MAX_BODY_BYTES) {
            throw new RequestBodyTooLargeException();
        }
        try (var input = request.getInputStream()) {
            byte[] bytes = input.readNBytes(MAX_BODY_BYTES + 1);
            if (bytes.length > MAX_BODY_BYTES) {
                throw new RequestBodyTooLargeException();
            }
            Map<String, Object> body = reader.readValue(bytes);
            if (body != null) {
                return body;
            }
        } catch (IOException | JacksonException exception) {
            throw new ValidationException(null);
        }
        throw new ValidationException(null);
    }

    private static boolean isJson(String contentType) {
        if (contentType == null) {
            return false;
        }
        try {
            return MediaType.APPLICATION_JSON.includes(MediaType.parseMediaType(contentType));
        } catch (InvalidMediaTypeException exception) {
            return false;
        }
    }
}
