package com.kjh.auth.login.adapter.in.web;

import com.kjh.auth.common.adapter.in.web.JsonObjectBodyReader;
import com.kjh.auth.common.adapter.in.web.ValidationException;
import com.kjh.auth.common.adapter.in.web.dto.FieldError;
import com.kjh.auth.common.adapter.in.web.dto.SuccessResponse;
import com.kjh.auth.login.application.port.in.SocialLoginUseCase;
import com.kjh.auth.login.application.port.in.dto.SocialLoginCommand;
import com.kjh.auth.login.domain.SocialProvider;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.Map;

@RestController
@ConditionalOnProperty(name = "auth.login.jwt.enabled", havingValue = "true")
public final class SocialLoginController {
    private static final int MAX_TOKEN_LENGTH = 4096;

    private final SocialLoginUseCase login;
    private final JsonObjectBodyReader bodyReader;

    public SocialLoginController(SocialLoginUseCase login, ObjectMapper json) {
        this.login = login;
        this.bodyReader = new JsonObjectBodyReader(json);
    }

    @Operation(summary = "소셜 로그인",
            description = "NextAuth 서버 연동용 API입니다. 브라우저에서 직접 호출하지 않습니다. "
                    + "프런트엔드는 NextAuth의 카카오·구글 로그인 기능을 사용하며, "
                    + "OAuth 인증 후 서버 콜백에서 Gateway를 통해 이 API를 호출합니다. "
                    + "NextAuth가 받은 카카오·구글 access token을 검증해 로그인합니다. "
                    + "연결된 계정이 없고 같은 이메일의 계정도 없으면 가입합니다. 응답은 로그인과 같습니다.")
    @PostMapping("/api/auth/social/login")
    public ResponseEntity<SuccessResponse> login(HttpServletRequest request) {
        var result = login.authenticate(toCommand(bodyReader.read(request)));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new SuccessResponse(200, LoginWebMapper.toResponse(result)));
    }

    static SocialLoginCommand toCommand(Map<String, Object> body) {
        SocialProvider provider = body.get("provider") instanceof String id
                ? SocialProvider.fromId(id).orElse(null) : null;
        if (provider == null) {
            throw invalid("provider", "지원하지 않는 소셜 로그인입니다.");
        }
        if (!(body.get("providerAccessToken") instanceof String token) || token.isBlank()
                || token.length() > MAX_TOKEN_LENGTH || token.chars().anyMatch(c -> c < 33 || c > 126)) {
            throw invalid("providerAccessToken", "소셜 로그인 토큰이 올바르지 않습니다.");
        }
        Object accountId = body.get("providerAccountId");
        if (accountId != null && !(accountId instanceof String)) {
            throw invalid("providerAccountId", "소셜 계정 ID가 올바르지 않습니다.");
        }
        return new SocialLoginCommand(provider, token, (String) accountId,
                body.get("name") instanceof String name ? name : null);
    }

    private static ValidationException invalid(String field, String message) {
        return new ValidationException(List.of(new FieldError(field, message)));
    }
}
