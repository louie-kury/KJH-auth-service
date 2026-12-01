package com.kjh.auth.adapter.in.web;

import com.kjh.auth.adapter.in.web.exception.RequestBodyTooLargeException;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;

class JsonObjectBodyReaderTest {
    private static final int MAX_BYTES = 16 * 1024;
    private static final String BODY = "{\"loginId\":\"PawKeeper\"}";
    private final JsonObjectBodyReader reader = new JsonObjectBodyReader(JsonMapper.builder().build());

    @Test
    void acceptsExactlySixteenKiB() {
        MockHttpServletRequest request = request(BODY + " ".repeat(MAX_BYTES - BODY.length()), MAX_BYTES);

        assertThat(reader.read(request)).containsOnlyKeys("loginId").containsEntry("loginId", "PawKeeper");
    }

    @Test
    void rejectsOversizedContentLengthBeforeOpeningTheInputStream() throws Exception {
        MockHttpServletRequest request = spy(request(BODY, MAX_BYTES + 1));

        assertThatThrownBy(() -> reader.read(request)).isInstanceOf(RequestBodyTooLargeException.class);
        verify(request, never()).getInputStream();
    }

    @ParameterizedTest
    @ValueSource(longs = {-1, 2})
    void rejectsOversizedActualBodyWithUnknownOrMisleadingContentLength(long contentLength) {
        MockHttpServletRequest request = request(BODY + " ".repeat(MAX_BYTES + 1 - BODY.length()), contentLength);

        assertThatThrownBy(() -> reader.read(request)).isInstanceOf(RequestBodyTooLargeException.class);
    }

    @Test
    void measuresTheLimitInUtf8Bytes() {
        String body = "{\"name\":\"" + "가".repeat(MAX_BYTES / 3) + "\"}";
        assertThat(body.length()).isLessThan(MAX_BYTES);
        assertThat(body.getBytes(StandardCharsets.UTF_8).length).isGreaterThan(MAX_BYTES);

        assertThatThrownBy(() -> reader.read(request(body, -1))).isInstanceOf(RequestBodyTooLargeException.class);
    }

    private static MockHttpServletRequest request(String body, long declaredLength) {
        MockHttpServletRequest request = new MockHttpServletRequest() {
            @Override
            public long getContentLengthLong() {
                return declaredLength;
            }
        };
        request.setContentType(MediaType.APPLICATION_JSON_VALUE);
        request.setContent(body.getBytes(StandardCharsets.UTF_8));
        return request;
    }
}
