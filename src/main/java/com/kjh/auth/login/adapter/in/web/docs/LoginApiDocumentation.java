package com.kjh.auth.login.adapter.in.web.docs;

import com.kjh.auth.common.adapter.in.web.dto.AuthApiSchemas;
import com.kjh.auth.common.adapter.in.web.dto.ErrorResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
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
    description = "로그인 기능이 활성화된 경우 신뢰된 BFF에서 호출합니다. "
        + "IP별 최근 10초에 3회까지 요청할 수 있으며 잘못된 본문도 횟수에 포함됩니다. "
        + "발급된 토큰은 BFF 서버에서 관리하고 브라우저에는 세션 쿠키를 제공하세요. 토큰 갱신은 별도 기능입니다.",
    parameters = @Parameter(
        name = "X-Client-IP",
        in = ParameterIn.HEADER,
        required = true,
        description = "신뢰 BFF가 덮어쓴 단일 IPv4 또는 IPv6 리터럴. 포트·목록·존 식별자 불가",
        schema = @Schema(
            type = "string",
            example = "192.0.2.1"
        )
    ),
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
            description = "로그인 성공. HTTP 응답은 캐시하지 않으며 토큰은 BFF 서버에 안전하게 보관하세요.",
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
                        "refreshToken": "example-refresh-token"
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
            responseCode = "403",
            ref = "#/components/responses/RequestSourceUntrusted"
        ),
        @ApiResponse(
            responseCode = "429",
            description = "RATE_LIMITED: IP별 요청 한도 초과. Retry-After 초 후 다시 시도하세요.",
            headers = @Header(
                name = "Retry-After",
                description = "재시도까지 남은 초. 현재 제한 상태에 따라 달라짐",
                schema = @Schema(
                    type = "integer",
                    format = "int64",
                    example = "10"
                )
            ),
            content = @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class),
                examples = @ExampleObject(
                    value = """
                    {
                      "code": 429,
                      "errorCode": "RATE_LIMITED",
                      "message": "요청이 너무 많습니다. 잠시 후 다시 시도해 주세요."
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
