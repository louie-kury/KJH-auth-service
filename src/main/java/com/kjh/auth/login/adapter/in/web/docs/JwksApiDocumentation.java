package com.kjh.auth.login.adapter.in.web.docs;

import com.kjh.auth.common.adapter.in.web.dto.AuthApiSchemas;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Operation(
    summary = "공개 서명 키 조회",
    description = "로그인 설정이 활성화된 경우 인증 없이 공개 서명 키를 조회할 수 있습니다. "
        + "Gateway는 JWT 헤더의 kid와 일치하는 공개 RSA 키로 서명을 검증합니다. "
        + "응답은 code·data 래퍼가 없는 표준 JWKS 객체입니다.",
    responses = {
        @ApiResponse(
            responseCode = "200",
            description = "공개 RSA 서명 검증 키 목록",
            content = @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = AuthApiSchemas.JwksResponse.class),
                examples = @ExampleObject(
                    value = """
                    {
                      "keys": [
                        {
                          "kty": "RSA",
                          "kid": "example-key-1",
                          "n": "example-public-modulus",
                          "e": "AQAB"
                        }
                      ]
                    }
                    """
                )
            )
        ),
        @ApiResponse(
            responseCode = "500",
            ref = "#/components/responses/InternalServerError"
        )
    }
)
public @interface JwksApiDocumentation {
}
