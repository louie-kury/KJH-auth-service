package com.kjh.auth.account.adapter.in.web.docs;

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
    summary = "본인 계정 정보 수정",
    description = "검증된 Access JWT의 본인 계정 성명·연락처·주소만 수정합니다. 미전달 필드는 유지합니다. "
            + "null·빈 문자열·빈 객체·미허용 필드는 거부합니다. 소셜 계정의 미등록 정보도 입력할 수 있습니다.",
    tags = "계정",
    parameters = @Parameter(
        name = "Authorization",
        in = ParameterIn.HEADER,
        description = "로그인 시 발급된 Access JWT",
        example = "Bearer <access-token>",
        required = true,
        schema = @Schema(type = "string")
    ),
    requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(
        required = true,
        content = @Content(
            mediaType = "application/json",
            schema = @Schema(implementation = UpdateMyAccountApiDocumentation.UpdateMyAccountRequest.class)
        )
    ),
    responses = {
        @ApiResponse(
            responseCode = "400",
            description = "잘못된 JSON·입력, 빈 요청·미허용 필드·null·빈 문자열",
            headers = @Header(name = "Cache-Control", schema = @Schema(type = "string", example = "no-store")),
            content = @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class),
                examples = @ExampleObject(name = "validationFailed", value = """
                {
                  "code": 400,
                  "errorCode": "VALIDATION_FAILED",
                  "message": "입력한 정보를 다시 확인해 주세요."
                }
                """)
            )
        ),
        @ApiResponse(
            responseCode = "413",
            description = "본문 16 KiB 초과",
            headers = @Header(name = "Cache-Control", schema = @Schema(type = "string", example = "no-store")),
            content = @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class),
                examples = @ExampleObject(name = "bodyTooLarge", value = """
                {
                  "code": 413,
                  "errorCode": "REQUEST_BODY_TOO_LARGE",
                  "message": "요청 내용이 너무 깁니다. 내용을 줄여 다시 시도해 주세요."
                }
                """)
            )
        ),
        @ApiResponse(
            responseCode = "415",
            description = "application/json이 아닌 요청",
            headers = @Header(name = "Cache-Control", schema = @Schema(type = "string", example = "no-store")),
            content = @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = ErrorResponse.class),
                examples = @ExampleObject(name = "unsupportedMediaType", value = """
                {
                  "code": 415,
                  "errorCode": "UNSUPPORTED_MEDIA_TYPE",
                  "message": "요청 형식이 올바르지 않습니다. 다시 시도해 주세요."
                }
                """)
            )
        ),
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
                      "message": "일시적으로 계정 정보를 수정할 수 없습니다. 잠시 후 다시 시도해 주세요."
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
public @interface UpdateMyAccountApiDocumentation {
    @Schema(minProperties = 1, additionalProperties = Schema.AdditionalPropertiesValue.FALSE)
    record UpdateMyAccountRequest(
            @Schema(description = "앞뒤 공백 제거 후 코드 포인트 2~50자, 내부 공백 불가",
                    example = "홍길동") String name,
            @Schema(pattern = "^010[0-9]{8}$", example = "01012345678") String phoneNumber,
            @Schema(description = "공백으로만 구성된 주소 불가", minLength = 1, maxLength = 255,
                    example = "서울특별시 중구 세종대로 110") String address) {}

}
