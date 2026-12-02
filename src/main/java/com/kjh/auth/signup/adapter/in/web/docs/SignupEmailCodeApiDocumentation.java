package com.kjh.auth.signup.adapter.in.web.docs;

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
    summary = "가입 이메일 인증번호 발송",
    description = "로그인 없이 가입할 이메일로 인증번호를 요청합니다. 202는 발송 요청 접수를 뜻하며 이메일 수신 완료를 보장하지 않습니다. "
        + "인증번호는 5분간 유효하고 새 발송이 성공하면 이전 번호는 사용할 수 없습니다.",
    parameters = @Parameter(
        name = "X-Client-IP",
        in = ParameterIn.HEADER,
        description = "신뢰 Gateway 피어에서 호출할 때 필수인 단일 IPv4 또는 IPv6 리터럴. 직접 연결은 실제 연결 IP 사용",
        schema = @Schema(
            type = "string",
            example = "192.0.2.1"
        )
    ),
    requestBody = @RequestBody(
        required = true,
        content = @Content(
            mediaType = "application/json",
            schema = @Schema(implementation = AuthApiSchemas.EmailCodeRequest.class)
        )
    ),
    responses = {
        @ApiResponse(
            responseCode = "202",
            description = "발송 요청 접수. data는 null입니다.",
            content = @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = AuthApiSchemas.EmptySuccess.class),
                examples = @ExampleObject(
                    value = """
                    {
                      "code": 202,
                      "data": null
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
            responseCode = "403",
            ref = "#/components/responses/RequestSourceUntrusted"
        ),
        @ApiResponse(
            responseCode = "409",
            description = "EMAIL_ALREADY_EXISTS: 기존·탈퇴 계정에 등록된 이메일입니다. 다른 이메일을 사용하세요.",
            content = @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class),
                examples = @ExampleObject(
                    value = """
                    {
                      "code": 409,
                      "errorCode": "EMAIL_ALREADY_EXISTS",
                      "message": "이미 사용 중인 이메일입니다. 다른 이메일을 입력해 주세요."
                    }
                    """
                )
            )
        ),
        @ApiResponse(
            responseCode = "429",
            description = "EMAIL_RESEND_COOLDOWN: 재발송 60초 제한. EMAIL_SEND_LIMIT_EXCEEDED: 이메일별 최근 1시간 발송 5회 도달. RATE_LIMITED: IP·서비스 전체 한도 초과. Retry-After에 표시된 초만큼 기다린 후 다시 요청하세요.",
            headers = @Header(
                name = "Retry-After",
                description = "재시도까지 남은 초. 현재 제한 상태에 따라 달라짐",
                schema = @Schema(
                    type = "integer",
                    format = "int64",
                    example = "60"
                )
            ),
            content = @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class),
                examples = @ExampleObject(
                    value = """
                    {
                      "code": 429,
                      "errorCode": "EMAIL_RESEND_COOLDOWN",
                      "message": "인증번호는 60초 간격으로 요청할 수 있습니다."
                    }
                    """
                )
            )
        ),
        @ApiResponse(
            responseCode = "503",
            description = "SERVICE_UNAVAILABLE: 발송 요청을 처리할 수 없습니다. 잠시 후 다시 시도하세요.",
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
public @interface SignupEmailCodeApiDocumentation {
}
