package com.kjh.auth.signup.adapter.in.web.docs;

import com.kjh.auth.common.adapter.in.web.dto.AuthApiSchemas;
import com.kjh.auth.common.adapter.in.web.dto.ErrorResponse;
import io.swagger.v3.oas.annotations.Operation;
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
    summary = "보호자 회원가입",
    description = "보호자 계정과 Member 프로필을 준비합니다. 닉네임 충돌 재개에는 이메일 증명을 다시 요구하지 않습니다.",
    requestBody = @RequestBody(
        required = true,
        content = @Content(
            mediaType = "application/json",
            schema = @Schema(implementation = AuthApiSchemas.CaregiverSignupRequest.class)
        )
    ),
    responses = {
        @ApiResponse(responseCode = "202", description = "계정 저장 완료, Member 프로필 준비 중. Auth가 자동 재시도합니다.",
                content = @Content(mediaType = "application/json",
                        schema = @Schema(implementation = AuthApiSchemas.CaregiverSignupSuccess.class))),
        @ApiResponse(
            responseCode = "201",
            description = "회원가입 성공",
            content = @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = AuthApiSchemas.CaregiverSignupSuccess.class),
                examples = @ExampleObject(
                    value = """
                    {
                      "code": 201,
                      "data": {
                        "uuid": "550e8400-e29b-41d4-a716-446655440000",
                        "loginId": "caregiver01",
                        "nickname": "초코보호자"
                      }
                    }
                    """
                )
            )
        ),
        @ApiResponse(
            responseCode = "400",
            description = "VALIDATION_FAILED: 입력값이 올바르지 않습니다. "
                + "EMAIL_VERIFICATION_PROOF_INVALID: 이메일을 다시 인증하세요. "
                + "EMAIL_VERIFICATION_EMAIL_MISMATCH: 인증한 이메일을 사용하거나 다시 인증하세요.",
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
            responseCode = "409",
            description = "LOGIN_ID_ALREADY_EXISTS: 아이디를 확인하세요. NICKNAME_ALREADY_EXISTS: 같은 계정에서 닉네임만 바꿔 재개하세요. "
                + "EMAIL_ALREADY_EXISTS: 다른 이메일을 인증하세요.",
            content = @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class),
                examples = @ExampleObject(
                    value = """
                    {
                      "code": 409,
                      "errorCode": "LOGIN_ID_ALREADY_EXISTS",
                      "message": "이미 사용 중인 아이디입니다. 다른 아이디를 입력해 주세요."
                    }
                    """
                )
            )
        ),
        @ApiResponse(
            responseCode = "503",
            description = "SERVICE_UNAVAILABLE: 일시적으로 가입을 처리할 수 없거나 같은 증명의 요청이 처리 중입니다. "
                + "잠시 후 다시 시도할 수 있으나 처리 중 상태가 남으면 증명의 남은 유효기간 동안 같은 증명으로 재시도해도 503이 반복될 수 있습니다. "
                + "Member가 프로필 생성을 거부한 경우에도 503이며, 계정은 저장되지만 로그인할 수 없습니다. 같은 아이디·이메일·비밀번호로 다시 요청하면 이메일 재인증 없이 가입을 이어갑니다.",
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
public @interface CaregiverSignupApiDocumentation {
}
