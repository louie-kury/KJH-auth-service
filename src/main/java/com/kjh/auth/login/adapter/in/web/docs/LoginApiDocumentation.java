package com.kjh.auth.login.adapter.in.web.docs;

import com.kjh.auth.common.adapter.in.web.dto.AuthApiSchemas;
import com.kjh.auth.common.adapter.in.web.dto.ErrorResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.parameters.RequestBody;
import io.swagger.v3.oas.annotations.responses.ApiResponse;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Operation(
    summary = "로그인",
    description = "로그인 기능이 활성화된 경우 아이디와 비밀번호로 로그인합니다. "
        + "BFF 전용 헤더나 클라이언트 IP 헤더 없이 호출할 수 있습니다. 토큰 갱신은 별도 기능입니다.",
    requestBody = @RequestBody(
        required = true,
        content = @Content(
            mediaType = "application/json",
            schema = @Schema(implementation = AuthApiSchemas.LoginRequest.class)
        )
    ),
    responses = {
        @ApiResponse(
            responseCode = "200",
            description = "로그인 성공. HTTP 응답은 캐시하지 않으며 발급된 토큰을 안전하게 보관하세요.",
            headers = @Header(
                name = "Cache-Control",
                schema = @Schema(
                    type = "string",
                    example = "no-store"
                )
            ),
            content = @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = AuthApiSchemas.LoginSuccess.class),
                examples = @ExampleObject(
                    value = """
                    {
                      "code": 200,
                      "data": {
                        "accessToken": "example-access-token",
                        "refreshToken": "example-refresh-token",
                        "sessionId": "dd8df758-9b4f-45d1-a2ac-044ed9e563df",
                        "accessTokenExpiresAt": "2026-12-10T00:00:00Z",
                        "sessionExpiresAt": "2026-12-16T00:00:00Z",
                        "replacedPreviousSession": false
                      }
                    }
                    """
                )
            )
        ),
        @ApiResponse(
            responseCode = "400",
            description = "VALIDATION_FAILED: 입력값이나 요청 형식이 올바르지 않습니다.",
            content = @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class),
                examples = @ExampleObject(
                    value = """
                    {
                      "code": 400,
                      "errorCode": "VALIDATION_FAILED",
                      "message": "입력한 정보를 다시 확인해 주세요."
                    }
                    """
                )
            )
        ),
        @ApiResponse(
            responseCode = "401",
            description = "INVALID_CREDENTIALS: 로그인에 실패했습니다. 아이디와 비밀번호를 확인해 주세요.",
            content = @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class),
                examples = @ExampleObject(
                    value = """
                    {
                      "code": 401,
                      "errorCode": "INVALID_CREDENTIALS",
                      "message": "아이디 또는 비밀번호를 확인해 주세요."
                    }
                    """
                )
            )
        ),
        @ApiResponse(
            responseCode = "503",
            description = "SERVICE_UNAVAILABLE: 일시적으로 로그인할 수 없습니다. 잠시 후 다시 시도하세요.",
            content = @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class),
                examples = @ExampleObject(
                    value = """
                    {
                      "code": 503,
                      "errorCode": "SERVICE_UNAVAILABLE",
                      "message": "일시적으로 요청을 처리할 수 없습니다. 잠시 후 다시 시도해 주세요."
                    }
                    """
                )
            )
        ),
        @ApiResponse(
            responseCode = "413",
            ref = "#/components/responses/RequestBodyTooLarge"
        ),
        @ApiResponse(
            responseCode = "415",
            ref = "#/components/responses/UnsupportedMediaType"
        ),
        @ApiResponse(
            responseCode = "500",
            ref = "#/components/responses/InternalServerError"
        )
    }
)
public @interface LoginApiDocumentation {
}
