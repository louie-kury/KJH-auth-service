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
    summary = "토큰 갱신",
    description = "Refresh Token으로 새 Access Token과 Refresh Token을 발급하고 이전 Refresh Token을 사용 처리합니다. "
        + "세션 ID와 sessionExpiresAt은 유지됩니다. 활성 세션에서 이미 사용된 Refresh Token이 제출되면 재사용으로 보고 "
        + "세션을 종료합니다(SESSION_COMPROMISED). 같은 세션의 갱신은 동시에 하나만 실행해야 합니다. "
        + "Access Token과 Auth 내부 키는 요구하지 않습니다. 요청 본문은 최대 16 KiB이며 모든 응답은 캐시하지 않습니다.",
    parameters = @Parameter(
        name = "Idempotency-Key",
        in = ParameterIn.HEADER,
        required = true,
        description = "갱신 작업별 새 UUID. 현재는 형식만 검사하며 같은 값의 재응답은 아직 지원하지 않으므로, "
            + "응답을 받지 못한 갱신을 이전 Refresh Token으로 재시도하면 재사용으로 판정되어 세션이 종료됩니다.",
        schema = @Schema(type = "string", format = "uuid")
    ),
    requestBody = @RequestBody(
        required = true,
        content = @Content(
            mediaType = "application/json",
            schema = @Schema(implementation = AuthApiSchemas.RefreshRequest.class)
        )
    ),
    responses = {
        @ApiResponse(
            responseCode = "200",
            description = "갱신 성공. 응답의 새 Refresh Token만 이후 갱신·로그아웃에 사용합니다.",
            headers = @Header(name = "Cache-Control", description = "no-store", schema = @Schema(type = "string")),
            content = @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = AuthApiSchemas.RefreshSuccess.class),
                examples = @ExampleObject(
                    value = """
                    {
                      "code": 200,
                      "data": {
                        "accessToken": "example-access-token",
                        "refreshToken": "example-refresh-token",
                        "sessionId": "dd8df758-9b4f-45d1-a2ac-044ed9e563df",
                        "accessTokenExpiresAt": "2026-12-10T00:00:00Z",
                        "sessionExpiresAt": "2026-12-16T00:00:00Z"
                      }
                    }
                    """
                )
            )
        ),
        @ApiResponse(
            responseCode = "400",
            description = "VALIDATION_FAILED: refreshToken·Idempotency-Key 형식 오류 또는 잘못된 JSON",
            headers = @Header(name = "Cache-Control", description = "no-store", schema = @Schema(type = "string")),
            content = @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class),
                examples = @ExampleObject(
                    value = """
                    {
                      "code": 400,
                      "errorCode": "VALIDATION_FAILED",
                      "message": "입력한 정보를 다시 확인해 주세요.",
                      "details": [
                        {
                          "field": "Idempotency-Key",
                          "message": "올바른 UUID 문자열을 입력해 주세요."
                        }
                      ]
                    }
                    """
                )
            )
        ),
        @ApiResponse(
            responseCode = "401",
            description = "세션 비활성. errorCode는 SESSION_COMPROMISED(재사용 탐지로 종료), SESSION_REPLACED, "
                + "SESSION_LOGGED_OUT, SESSION_EXPIRED, SESSION_INVALID(부재 토큰) 중 하나입니다. 다시 로그인해야 합니다.",
            headers = @Header(name = "Cache-Control", description = "no-store", schema = @Schema(type = "string")),
            content = @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class),
                examples = @ExampleObject(
                    value = """
                    {
                      "code": 401,
                      "errorCode": "SESSION_COMPROMISED",
                      "message": "로그인 세션이 종료되었습니다. 다시 로그인해 주세요."
                    }
                    """
                )
            )
        ),
        @ApiResponse(
            responseCode = "413",
            description = "REQUEST_BODY_TOO_LARGE: 요청 본문 16 KiB 초과",
            headers = @Header(name = "Cache-Control", description = "no-store", schema = @Schema(type = "string")),
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class))
        ),
        @ApiResponse(
            responseCode = "415",
            description = "UNSUPPORTED_MEDIA_TYPE: Content-Type 누락 또는 application/json이 아닌 요청",
            headers = @Header(name = "Cache-Control", description = "no-store", schema = @Schema(type = "string")),
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class))
        ),
        @ApiResponse(
            responseCode = "503",
            description = "SERVICE_UNAVAILABLE: 세션 저장소 또는 토큰 서명 장애. 갱신 결과를 확인할 수 없으므로 성공으로 처리하지 않습니다.",
            headers = @Header(name = "Cache-Control", description = "no-store", schema = @Schema(type = "string")),
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class))
        )
    }
)
public @interface RefreshApiDocumentation {
}
