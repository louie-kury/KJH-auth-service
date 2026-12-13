package com.kjh.auth.account.adapter.in.web;

import com.kjh.auth.account.application.port.in.dto.MyAccountResult;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;
import java.util.UUID;

@Schema(requiredProperties = {"accountId", "loginId", "name", "phoneNumber", "email", "address", "gender",
        "birthDate"})
public record MyAccountResponse(
        @Schema(format = "uuid") UUID accountId,
        @Schema(types = {"string", "null"}, description = "소셜 계정은 null") String loginId,
        String name,
        @Schema(types = {"string", "null"}, description = "미등록 연락처는 null") String phoneNumber,
        String email,
        @Schema(types = {"string", "null"}, description = "미등록 주소는 null") String address,
        @Schema(types = {"string", "null"}, allowableValues = {"MALE", "FEMALE", "UNKNOWN"}, description = "소셜 계정은 null")
        String gender,
        @Schema(types = {"string", "null"}, format = "date", description = "소셜 계정은 null") LocalDate birthDate) {
    static MyAccountResponse from(MyAccountResult result) {
        return new MyAccountResponse(result.accountId(), result.loginId(), result.name(), result.phoneNumber(),
                result.email(), result.address(), result.gender(), result.birthDate());
    }

    @Override
    public String toString() {
        return "MyAccountResponse[redacted]";
    }
}
