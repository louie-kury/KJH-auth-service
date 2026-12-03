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
    summary = "가입 이메일 증명 폐기",
    description = "로그인 없이 emailVerificationProof를 전달해 가입 증명을 폐기합니다. 가입 취소나 화면 이탈 시 호출하고 보관한 증명을 삭제하세요. "
        + "이미 사용·만료·폐기됐거나 없는 증명도 200을 반환합니다. 다른 목적의 증명과 인증번호는 변경하지 않습니다. "
        + "폐기 전에 증명 확인을 통과한 가입은 완료될 수 있으므로 가입 제출 중에는 결과를 먼저 확인하세요.",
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
            schema = @Schema(implementation = AuthApiSchemas.EmailProofRevokeRequest.class)
        )
    ),
    responses = {
        @ApiResponse(
            responseCode = "200",
            description = "폐기 처리 완료. data는 null입니다.",
            headers = @Header(
                name = "Cache-Control",
                schema = @Schema(
                    type = "string",
                    example = "no-store"
                )
            ),
            content = @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = AuthApiSchemas.EmptySuccess.class),
                examples = @ExampleObject(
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
            description = "VALIDATION_FAILED: 입력값이나 요청 형식이 올바르지 않습니다. EMAIL_VERIFICATION_PROOF_INVALID: 증명 문자열 형식 오류입니다.",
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
            responseCode = "503",
            description = "SERVICE_UNAVAILABLE: 폐기 결과를 확인할 수 없습니다. 같은 증명으로 다시 시도할 수 있습니다.",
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
public @interface SignupEmailProofRevokeApiDocumentation {
}
