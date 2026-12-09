package com.kjh.auth.withdrawal.adapter.in.web.docs;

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
    summary = "비밀번호 재확인 후 회원탈퇴",
    description = "로그인 상태와 현재 비밀번호를 확인해 탈퇴합니다. 탈퇴는 취소할 수 없습니다. "
            + "Member 정리는 별도로 처리합니다.",
    tags = "회원탈퇴",
    parameters = @Parameter(
        name = "Authorization",
        in = ParameterIn.HEADER,
        description = "로그인 시 발급된 Access JWT",
        example = "Bearer <access-token>",
        required = true,
        schema = @Schema(type = "string")
    ),
    requestBody = @RequestBody(
        required = true,
        content = @Content(
            mediaType = "application/json",
            schema = @Schema(implementation = WithdrawalApiDocumentation.WithdrawalRequest.class)
        )
    ),
    responses = {
        @ApiResponse(
            responseCode = "200",
            description = "Auth 탈퇴 완료",
            headers = @Header(
                name = "Cache-Control",
                schema = @Schema(type = "string", example = "no-store")
            ),
            content = @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = WithdrawalApiDocumentation.WithdrawalSuccess.class),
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
            description = "입력 오류",
            headers = @Header(
                name = "Cache-Control",
                schema = @Schema(type = "string", example = "no-store")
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
                              "field": "password",
                              "message": "현재 비밀번호를 입력해 주세요."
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
            responseCode = "401",
            description = "인증 또는 비밀번호 오류",
            headers = @Header(
                name = "Cache-Control",
                schema = @Schema(type = "string", example = "no-store")
            ),
            content = @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class),
                examples = {
                    @ExampleObject(
                        name = "authenticationRequired",
                        value = """
                        {
                          "code": 401,
                          "errorCode": "AUTHENTICATION_REQUIRED",
                          "message": "다시 로그인한 후 시도해 주세요."
                        }
                        """
                    ),
                    @ExampleObject(
                        name = "invalidPassword",
                        value = """
                        {
                          "code": 401,
                          "errorCode": "INVALID_PASSWORD",
                          "message": "현재 비밀번호를 확인해 주세요."
                        }
                        """
                    )
                }
            )
        ),
        @ApiResponse(
            responseCode = "409",
            description = "비밀번호가 없는 계정",
            headers = @Header(
                name = "Cache-Control",
                schema = @Schema(type = "string", example = "no-store")
            ),
            content = @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class),
                examples = @ExampleObject(
                    name = "socialAccount",
                    value = """
                    {
                      "code": 409,
                      "errorCode": "WITHDRAWAL_NOT_ALLOWED",
                      "message": "현재 계정은 비밀번호 확인을 통한 탈퇴를 지원하지 않습니다."
                    }
                    """
                )
            )
        ),
        @ApiResponse(
            responseCode = "413",
            description = "요청 본문 크기 초과",
            headers = @Header(
                name = "Cache-Control",
                schema = @Schema(type = "string", example = "no-store")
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
            description = "지원하지 않는 요청 형식",
            headers = @Header(
                name = "Cache-Control",
                schema = @Schema(type = "string", example = "no-store")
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
            description = "일시적인 처리 장애",
            headers = @Header(
                name = "Cache-Control",
                schema = @Schema(type = "string", example = "no-store")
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
                      "message": "일시적으로 탈퇴를 처리할 수 없습니다. 잠시 후 다시 시도해 주세요."
                    }
                    """
                )
            )
        ),
        @ApiResponse(
            responseCode = "500",
            description = "내부 오류",
            headers = @Header(
                name = "Cache-Control",
                schema = @Schema(type = "string", example = "no-store")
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
public @interface WithdrawalApiDocumentation {
    record WithdrawalRequest(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED, accessMode = Schema.AccessMode.WRITE_ONLY)
            String password) {
        @Override
        public String toString() {
            return "WithdrawalRequest[redacted]";
        }
    }

    @Schema(requiredProperties = {"code", "data"})
    record WithdrawalSuccess(
            @Schema(example = "200", _const = "200") int code,
            @Schema(types = "null") Object data) {}
}
