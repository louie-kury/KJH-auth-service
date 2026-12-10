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
    summary = "로그아웃",
    description = "Refresh Token에 연결된 Auth 세션만 종료합니다. 종료·만료·부재 토큰도 동일 성공이며 "
        + "Access Token은 요구하지 않습니다. 인증된 BFF의 요청을 Gateway가 내부 키로 전달해야 합니다. "
        + "요청 본문은 최대 16 KiB이며 모든 성공·오류 응답은 캐시하지 않습니다.",
    parameters = @Parameter(
        name = "X-Auth-Internal-Key",
        in = ParameterIn.HEADER,
        description = "Gateway가 주입하는 Auth 전용 비밀값. 브라우저에 전달하지 않음",
        required = true
    ),
    requestBody = @RequestBody(
        required = true,
        content = @Content(
            mediaType = "application/json",
            schema = @Schema(implementation = AuthApiSchemas.LogoutRequest.class)
        )
    ),
    responses = {
        @ApiResponse(
            responseCode = "200",
            description = "세션 종료 또는 정상 형식의 종료·만료·부재 토큰",
            headers = @Header(
                name = "Cache-Control",
                schema = @Schema(
                    type = "string",
                    example = "no-store"
                )
            ),
            content = @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = AuthApiSchemas.LogoutSuccess.class),
                examples = @ExampleObject(
                    name = "success",
                    value = """
                    {
                      "code": 200,
                      "data": null
                    }
                    """
                )
            )
        ),
        @ApiResponse(
            responseCode = "400",
            description = "VALIDATION_FAILED: 필수값·형식 오류 또는 잘못된 JSON",
            headers = @Header(
                name = "Cache-Control",
                schema = @Schema(
                    type = "string",
                    example = "no-store"
                )
            ),
            content = @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class),
                examples = {
                    @ExampleObject(
                        name = "fieldValidation",
                        value = """
                        {
                          "code": 400,
                          "errorCode": "VALIDATION_FAILED",
                          "message": "입력한 정보를 다시 확인해 주세요.",
                          "details": [
                            {
                              "field": "refreshToken",
                              "message": "Refresh Token은 43자 Base64URL 문자열이어야 합니다."
                            }
                          ]
                        }
                        """
                    ),
                    @ExampleObject(
                        name = "invalidJson",
                        value = """
                        {
                          "code": 400,
                          "errorCode": "VALIDATION_FAILED",
                          "message": "입력한 정보를 다시 확인해 주세요."
                        }
                        """
                    )
                }
            )
        ),
        @ApiResponse(
            responseCode = "403",
            description = "REQUEST_SOURCE_UNTRUSTED: 내부 호출 키 누락·불일치·중복",
            headers = @Header(
                name = "Cache-Control",
                schema = @Schema(
                    type = "string",
                    example = "no-store"
                )
            ),
            content = @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class),
                examples = @ExampleObject(
                    name = "untrustedCaller",
                    value = """
                    {
                      "code": 403,
                      "errorCode": "REQUEST_SOURCE_UNTRUSTED",
                      "message": "허용되지 않은 호출 경로입니다."
                    }
                    """
                )
            )
        ),
        @ApiResponse(
            responseCode = "413",
            description = "REQUEST_BODY_TOO_LARGE: 실제 요청 본문이 16 KiB를 초과",
            headers = @Header(
                name = "Cache-Control",
                schema = @Schema(
                    type = "string",
                    example = "no-store"
                )
            ),
            content = @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class),
                examples = @ExampleObject(
                    name = "bodyTooLarge",
                    value = """
                    {
                      "code": 413,
                      "errorCode": "REQUEST_BODY_TOO_LARGE",
                      "message": "요청 내용이 너무 깁니다. 내용을 줄여 다시 시도해 주세요."
                    }
                    """
                )
            )
        ),
        @ApiResponse(
            responseCode = "415",
            description = "UNSUPPORTED_MEDIA_TYPE: Content-Type 누락 또는 미지원 형식",
            headers = @Header(
                name = "Cache-Control",
                schema = @Schema(
                    type = "string",
                    example = "no-store"
                )
            ),
            content = @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class),
                examples = @ExampleObject(
                    name = "unsupportedMediaType",
                    value = """
                    {
                      "code": 415,
                      "errorCode": "UNSUPPORTED_MEDIA_TYPE",
                      "message": "요청 형식이 올바르지 않습니다. 다시 시도해 주세요."
                    }
                    """
                )
            )
        ),
        @ApiResponse(
            responseCode = "503",
            description = "SERVICE_UNAVAILABLE: 세션 저장소 장애 또는 종료 확인 불가",
            headers = @Header(
                name = "Cache-Control",
                schema = @Schema(
                    type = "string",
                    example = "no-store"
                )
            ),
            content = @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class),
                examples = @ExampleObject(
                    name = "serviceUnavailable",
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
            responseCode = "500",
            description = "INTERNAL_SERVER_ERROR: 예상하지 못한 내부 오류",
            headers = @Header(
                name = "Cache-Control",
                schema = @Schema(
                    type = "string",
                    example = "no-store"
                )
            ),
            content = @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class),
                examples = @ExampleObject(
                    name = "internalServerError",
                    value = """
                    {
                      "code": 500,
                      "errorCode": "INTERNAL_SERVER_ERROR",
                      "message": "일시적으로 요청을 처리할 수 없습니다. 잠시 후 다시 시도해 주세요."
                    }
                    """
                )
            )
        )
    }
)
public @interface LogoutApiDocumentation {
}
