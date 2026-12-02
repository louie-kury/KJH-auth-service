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
    summary = "가입 이메일 인증번호 검증",
    description = "로그인 없이 이메일과 인증번호를 전달합니다. 성공하면 인증번호는 사용할 수 없으며 "
        + "인증한 이메일의 보호자 가입에 사용할 일회용 증명을 반환합니다. 증명은 10분간 유효합니다. "
        + "증명을 잃어버리거나 저장하지 못하면 이메일 인증을 다시 진행하세요.",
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
            schema = @Schema(implementation = AuthApiSchemas.EmailVerifyRequest.class)
        )
    ),
    responses = {
        @ApiResponse(
            responseCode = "200",
            description = "인증 성공. data.emailVerificationProof를 가입 요청에 그대로 전달하세요.",
            headers = @Header(
                name = "Cache-Control",
                schema = @Schema(
                    type = "string",
                    example = "no-store"
                )
            ),
            content = @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = AuthApiSchemas.EmailVerifySuccess.class),
                examples = @ExampleObject(
                    value = """
                    {
                      "code": 200,
                      "data": {
                        "emailVerificationProof": "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA"
                      }
                    }
                    """
                )
            )
        ),
        @ApiResponse(
            responseCode = "400",
            description = "VALIDATION_FAILED: 입력값이나 요청 형식이 올바르지 않습니다. VERIFICATION_CODE_MISMATCH: 인증번호를 확인하세요. VERIFICATION_CODE_UNAVAILABLE: 미발급·만료·소비·다섯 번째 불일치 등으로 사용할 수 없으므로 인증번호를 다시 요청하세요.",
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
            description = "EMAIL_ALREADY_EXISTS: 기존·탈퇴 계정에 등록된 이메일입니다. 발송 후 가입된 경우도 포함합니다. 다른 이메일을 사용하세요.",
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
            description = "RATE_LIMITED: IP별 검증 요청 또는 이메일별 검증 실패 한도 초과입니다. Retry-After 초 후 다시 시도하세요.",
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
                      "errorCode": "RATE_LIMITED",
                      "message": "요청이 너무 많습니다. 잠시 후 다시 시도해 주세요."
                    }
                    """
                )
            )
        ),
        @ApiResponse(
            responseCode = "503",
            description = "SERVICE_UNAVAILABLE: 인증 요청을 처리할 수 없습니다. 잠시 후 다시 시도하세요. 증명을 받지 못했다면 이메일 인증을 다시 진행하세요.",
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
public @interface SignupEmailVerifyApiDocumentation {
}
