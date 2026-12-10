package com.kjh.auth.common.adapter.in.web.dto;
import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(requiredProperties = {"code", "errorCode", "message"})
public record ErrorResponse(
        @Schema(description = "HTTP 상태 코드", example = "400") int code,
        @Schema(description = "오류 분기에 사용할 고정 코드", example = "VALIDATION_FAILED") String errorCode,
        @Schema(description = "사용자에게 보여 줄 안내", example = "입력한 정보를 다시 확인해 주세요.") String message,
        @Schema(description = "식별 가능한 필드 검증 오류 목록. 필드를 식별할 수 없거나 다른 오류라면 생략")
        List<FieldError> details) {}
