package com.kjh.auth.account.adapter.in.web.docs;

import com.kjh.auth.account.adapter.in.web.MyAccountResponse;
import com.kjh.auth.common.adapter.in.web.dto.ErrorResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.headers.Header;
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
    summary = "본인 계정 정보 조회",
    description = "Access JWT의 sub로 본인 계정 정보만 조회합니다. 다른 계정을 지정할 수 없습니다. "
            + "소셜 계정의 loginId·gender·birthDate와 미등록 phoneNumber·address는 null입니다.",
    tags = "계정",
    parameters = @Parameter(
        name = "Authorization",
        in = ParameterIn.HEADER,
        description = "로그인 시 발급된 Access JWT",
        example = "Bearer <access-token>",
        required = true,
        schema = @Schema(type = "string")
    ),
    responses = {
        @ApiResponse(
            responseCode = "200",
            description = "본인 계정 정보",
            headers = @Header(name = "Cache-Control", schema = @Schema(type = "string", example = "no-store")),
            content = @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = MyAccountApiDocumentation.MyAccountSuccess.class),
                examples = @ExampleObject(
                    name = "success",
                    value = """
                    {
                      "code": 200,
                      "data": {
                        "accountId": "3f2b8c1e-7d4a-4e9b-9a51-2c6f0e8d1b7a",
                        "loginId": "caregiver01",
                        "name": "홍길동",
                        "phoneNumber": "01012345678",
                        "email": "caregiver@example.com",
                        "address": "서울특별시 중구 세종대로 110",
                        "gender": "FEMALE",
                        "birthDate": "1980-05-17"
                      }
                    }
                    """
                )
            )
        ),
        @ApiResponse(
            responseCode = "401",
            description = "토큰 누락·오류, 비활성 세션, 정지·탈퇴 계정",
            headers = @Header(name = "Cache-Control", schema = @Schema(type = "string", example = "no-store")),
            content = @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class),
                examples = @ExampleObject(
                    name = "authenticationRequired",
                    value = """
                    {
                      "code": 401,
                      "errorCode": "AUTHENTICATION_REQUIRED",
                      "message": "다시 로그인한 후 시도해 주세요."
                    }
                    """
                )
            )
        ),
        @ApiResponse(
            responseCode = "503",
            description = "세션·계정 저장소 장애",
            headers = @Header(name = "Cache-Control", schema = @Schema(type = "string", example = "no-store")),
            content = @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class),
                examples = @ExampleObject(
                    name = "serviceUnavailable",
                    value = """
                    {
                      "code": 503,
                      "errorCode": "SERVICE_UNAVAILABLE",
                      "message": "일시적으로 계정 정보를 조회할 수 없습니다. 잠시 후 다시 시도해 주세요."
                    }
                    """
                )
            )
        ),
        @ApiResponse(
            responseCode = "500",
            description = "내부 오류",
            headers = @Header(name = "Cache-Control", schema = @Schema(type = "string", example = "no-store")),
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
public @interface MyAccountApiDocumentation {
    @Schema(requiredProperties = {"code", "data"})
    record MyAccountSuccess(@Schema(example = "200", _const = "200") int code, MyAccountResponse data) {}
}
