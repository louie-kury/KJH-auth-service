package com.kjh.auth.login.adapter.in.web.docs;

import com.kjh.auth.common.adapter.in.web.dto.AuthApiSchemas;
import com.kjh.auth.common.adapter.in.web.dto.ErrorResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Content;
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
        + "Access Token은 요구하지 않습니다. 인증된 BFF의 요청을 Gateway가 내부 키로 전달해야 합니다.",
    parameters = @Parameter(
        name = "X-Auth-Internal-Key",
        in = ParameterIn.HEADER,
        description = "Gateway가 주입하는 Auth 전용 비밀값. 브라우저에 전달하지 않음",
        required = true
    ),
    requestBody = @RequestBody(
        required = true,
        content = @Content(mediaType = "application/json",
            schema = @Schema(implementation = AuthApiSchemas.LogoutRequest.class))
    ),
    responses = {
        @ApiResponse(responseCode = "200", description = "세션 종료 또는 정상 형식의 종료·만료·부재 토큰",
            content = @Content(mediaType = "application/json",
                schema = @Schema(implementation = AuthApiSchemas.EmptySuccess.class))),
        @ApiResponse(responseCode = "400", description = "VALIDATION_FAILED: 요청 형식 오류",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class))),
        @ApiResponse(responseCode = "403", description = "REQUEST_SOURCE_UNTRUSTED: 내부 호출 인증 실패",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class))),
        @ApiResponse(responseCode = "413", ref = "#/components/responses/RequestBodyTooLarge"),
        @ApiResponse(responseCode = "415", ref = "#/components/responses/UnsupportedMediaType"),
        @ApiResponse(responseCode = "503", description = "SERVICE_UNAVAILABLE: 세션 저장소 장애",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ErrorResponse.class)))
    }
)
public @interface LogoutApiDocumentation {
}
