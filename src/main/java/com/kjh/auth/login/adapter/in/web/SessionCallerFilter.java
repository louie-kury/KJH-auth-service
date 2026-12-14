package com.kjh.auth.login.adapter.in.web;

import com.kjh.auth.common.adapter.in.web.dto.ErrorResponse;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Collections;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.UrlPathHelper;
import tools.jackson.databind.ObjectMapper;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
@ConditionalOnProperty(name = "auth.login.jwt.enabled", havingValue = "true")
public final class SessionCallerFilter extends OncePerRequestFilter {
    private final byte[] currentKey;
    private final byte[] previousKey;
    private final ObjectMapper json;

    public SessionCallerFilter(@Value("${AUTH_SESSION_INTERNAL_KEY:}") String currentKey,
            @Value("${AUTH_SESSION_PREVIOUS_INTERNAL_KEY:}") String previousKey, ObjectMapper json) {
        this.currentKey = requireKey(currentKey);
        this.previousKey = previousKey.isEmpty() ? null : requireKey(previousKey);
        this.json = json;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = UrlPathHelper.defaultInstance.getPathWithinApplication(request);
        return !path.equals("/api/auth/logout") && !path.startsWith("/internal/auth/")
                && !path.equals("/api/auth/bff-sessions") && !path.startsWith("/api/auth/bff-sessions/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        response.setHeader("Cache-Control", "no-store");
        if (UrlPathHelper.defaultInstance.getPathWithinApplication(request).equals("/api/auth/logout")) {
            chain.doFilter(request, response);
            return;
        }
        var headers = Collections.list(request.getHeaders("X-Auth-Internal-Key"));
        if (headers.size() == 1) {
            byte[] supplied = headers.get(0).getBytes(StandardCharsets.UTF_8);
            boolean current = MessageDigest.isEqual(currentKey, supplied);
            boolean previous = previousKey != null && MessageDigest.isEqual(previousKey, supplied);
            if (current || previous) {
                chain.doFilter(request, response);
                return;
            }
        }
        response.setStatus(403);
        response.setContentType("application/json");
        json.writeValue(response.getOutputStream(), new ErrorResponse(403, "REQUEST_SOURCE_UNTRUSTED",
                "허용되지 않은 호출 경로입니다.", null));
    }

    private static byte[] requireKey(String value) {
        if (value.length() < 32 || value.length() > 256 || value.chars().anyMatch(c -> c < 33 || c > 126)) {
            throw new IllegalArgumentException(
                    "Session internal key must contain 32 to 256 printable ASCII characters");
        }
        return value.getBytes(StandardCharsets.US_ASCII);
    }
}
