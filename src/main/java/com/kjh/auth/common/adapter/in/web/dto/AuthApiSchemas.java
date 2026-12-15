package com.kjh.auth.common.adapter.in.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/** OpenAPI 전용 스키마이며 실제 HTTP 요청 바인딩과 응답 생성에는 사용하지 않습니다. */
public final class AuthApiSchemas {
    private AuthApiSchemas() {
    }

    @Schema(name = "JwksResponse", requiredProperties = {"keys"})
    public record JwksResponse(List<RsaPublicJwk> keys) {
    }

    @Schema(name = "RsaPublicJwk", requiredProperties = {"kty", "kid", "n", "e"},
            description = "2048비트 이상의 공개 RSA 키. 개인키 필드는 포함하지 않으며 선택 JWK 메타데이터가 추가될 수 있음")
    public record RsaPublicJwk(
            @Schema(allowableValues = {"RSA"}, example = "RSA") String kty,
            @Schema(description = "JWT 헤더의 kid로 선택하는 고유 키 식별자", example = "example-key-1") String kid,
            @Schema(description = "Base64urlUInt로 인코딩한 RSA modulus. 예시는 설명용 가상 값으로 실제 키가 아님",
                    example = "example-public-modulus") String n,
            @Schema(description = "Base64urlUInt로 인코딩한 RSA 공개 지수", example = "AQAB") String e) {
    }

    @Schema(name = "LoginIdCheckRequest", requiredProperties = {"loginId"})
    public record LoginIdCheckRequest(
            @Schema(description = "ASCII 영문·숫자 4~20자. 공백 불가, 비교 시 대소문자 무시",
                    pattern = "^[A-Za-z0-9]{4,20}$", example = "caregiver01") String loginId) {
    }

    @Schema(name = "NicknameCheckRequest", requiredProperties = {"nickname"})
    public record NicknameCheckRequest(
            @Schema(description = "완성된 한글·영문·숫자 2~10자. 공백 제거·정규화 없음, 중복 비교 시 영문 대소문자 무시",
                    pattern = "^[가-힣A-Za-z0-9]{2,10}$", example = "초코보호자") String nickname) {
    }

    @Schema(name = "EmailCodeRequest", requiredProperties = {"email"})
    public record EmailCodeRequest(
            @Schema(description = "앞뒤 공백 제거 후 ASCII 이메일, 전체 254자 이하·로컬 부분 64자 이하. "
                    + "전체를 소문자로 정규화하며 +tag와 점 보존", example = "user@example.com") String email) {
    }

    @Schema(name = "EmailVerifyRequest", requiredProperties = {"email", "code"})
    public record EmailVerifyRequest(
            @Schema(description = "발송 요청과 같은 이메일 정규화·검증 기준", example = "user@example.com") String email,
            @Schema(description = "발송 후 5분간 유효한 ASCII 숫자 6자리 문자열. 예시는 가상 값",
                    pattern = "^[0-9]{6}$", example = "012345") String code) {
    }

    @Schema(name = "EmailProofRevokeRequest", requiredProperties = {"emailVerificationProof"})
    public record EmailProofRevokeRequest(
            @Schema(description = "검증 응답의 증명을 변경 없이 전달. 32바이트의 정규 URL-safe Base64(패딩 없음). "
                    + "예시는 가상 값", pattern = "^[A-Za-z0-9_-]{42}[AEIMQUYcgkosw048]$",
                    example = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA") String emailVerificationProof) {
    }

    @Schema(name = "CaregiverSignupRequest", requiredProperties = {"loginId", "name", "nickname", "password",
            "phoneNumber", "gender", "birthDate", "address", "termsAgreed", "email"})
    public record CaregiverSignupRequest(
            @Schema(description = "ASCII 영문·숫자 4~20자, 대소문자 무시 비교",
                    pattern = "^[A-Za-z0-9]{4,20}$", example = "caregiver01") String loginId,
            @Schema(description = "앞뒤 공백 제거 후 코드 포인트 2~50자, 중간 공백 불가", example = "홍길동") String name,
            @Schema(description = "완성된 한글·영문·숫자 2~10자, 정규화 없음",
                    pattern = "^[가-힣A-Za-z0-9]{2,10}$", example = "초코보호자") String nickname,
            @Schema(description = "NFC 정규화 후 코드 포인트 8~64자. 앞뒤 공백 보존. 제어 문자·짝 없는 서로게이트·"
                    + "공백만인 값·아이디와 대소문자 무시 일치 불가. 예시는 가상 값",
                    format = "password", example = "test1234") String password,
            @Schema(pattern = "^010[0-9]{8}$", description = "010으로 시작하는 ASCII 숫자 11자리. 예시는 가상 값",
                    example = "01000000000") String phoneNumber,
            @Schema(allowableValues = {"MALE", "FEMALE", "UNKNOWN"}, example = "UNKNOWN") String gender,
            @Schema(description = "1000-01-01부터 Asia/Seoul 기준 오늘까지의 실제 날짜",
                    format = "date", example = "1990-01-01") String birthDate,
            @Schema(description = "코드 포인트 최대 255자, 공백만인 값 불가. 입력 그대로 저장. 예시는 가상 주소",
                    maxLength = 255, example = "서울시 예시로 1") String address,
            @Schema(description = "필수 약관 동의: true만 허용", type = "boolean", example = "true") boolean termsAgreed,
            @Schema(description = "발송 요청과 같은 이메일 정규화·검증 기준", example = "user@example.com") String email,
            @Schema(description = "신규 가입 필수, 미완료 가입 재개 시 생략 가능. 검증 응답에서 받은 일회용 증명. 인증 이메일·보호자 가입 목적에 묶이며 10분 유효. "
                    + "정규 URL-safe Base64를 변경 없이 전달. 예시는 가상 값",
                    pattern = "^[A-Za-z0-9_-]{42}[AEIMQUYcgkosw048]$",
                    example = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA") String emailVerificationProof) {
    }

    @Schema(name = "LogoutSuccess", requiredProperties = {"code", "data"})
    public record LogoutSuccess(
            @Schema(description = "로그아웃 성공 HTTP 상태 코드", example = "200", _const = "200") int code,
            @Schema(types = {"null"}, description = "반환 데이터 없음") Object data) {
    }

    @Schema(name = "LogoutRequest", requiredProperties = {"refreshToken"})
    public record LogoutRequest(
            @Schema(description = "32바이트 난수를 패딩 없이 인코딩한 43자 Base64URL 문자열",
                    pattern = "^[A-Za-z0-9_-]{43}$") String refreshToken) {
        @Override
        public String toString() {
            return "LogoutRequest[]";
        }
    }

    @Schema(name = "RefreshRequest", requiredProperties = {"refreshToken"})
    public record RefreshRequest(
            @Schema(description = "가장 최근에 발급받은 Refresh Token. 32바이트 난수를 패딩 없이 인코딩한 43자 Base64URL 문자열",
                    pattern = "^[A-Za-z0-9_-]{43}$") String refreshToken) {
        @Override
        public String toString() {
            return "RefreshRequest[]";
        }
    }

    @Schema(name = "RefreshSuccess", requiredProperties = {"code", "data"})
    public record RefreshSuccess(@Schema(example = "200") int code, RefreshResponse data) {
    }

    @Schema(name = "LoginRequest", requiredProperties = {"loginId", "password"})
    public record LoginRequest(
            @Schema(pattern = "^[A-Za-z0-9]{4,20}$", description = "ASCII 영문·숫자 4~20자, 대소문자 무시 비교",
                    example = "caregiver01") String loginId,
            @Schema(description = "문자열 필수. NFC 정규화, 대소문자·앞뒤 공백 보존. 짝 없는 서로게이트 불가. "
                    + "가입 시 길이·구성 규칙은 적용하지 않음. 예시는 가상 값",
                    format = "password", example = "example-password-123!") String password) {
    }

    @Schema(name = "CaregiverSignupSuccess", requiredProperties = {"code", "data"})
    public record CaregiverSignupSuccess(@Schema(example = "201") int code, CaregiverSignupResponse data) {
    }

    @Schema(name = "AvailabilitySuccess", requiredProperties = {"code", "data"})
    public record AvailabilitySuccess(@Schema(example = "200") int code, AvailabilityData data) {
    }

    @Schema(name = "AvailabilityData", requiredProperties = {"available"})
    public record AvailabilityData(@Schema(description = "사용 가능하면 true, 이미 등록됐으면 false") boolean available) {
    }

    @Schema(name = "LoginSuccess", requiredProperties = {"code", "data"})
    public record LoginSuccess(@Schema(example = "200") int code, LoginResponse data) {
    }

    @Schema(name = "EmailVerifySuccess", requiredProperties = {"code", "data"})
    public record EmailVerifySuccess(@Schema(example = "200") int code, EmailProofData data) {
    }

    @Schema(name = "EmailProofData", requiredProperties = {"emailVerificationProof"})
    public record EmailProofData(
            @Schema(description = "유효기간 10분의 일회용 가입 증명. 실제 값을 해석·변경하지 않음. 예시는 가상 값",
                    example = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA") String emailVerificationProof) {
    }

    @Schema(name = "EmptySuccess", requiredProperties = {"code", "data"})
    public record EmptySuccess(@Schema(description = "발송 접수는 202, 증명 폐기는 200", allowableValues = {"200", "202"}) int code,
            @Schema(types = {"null"}, description = "반환 데이터 없음") Object data) {
    }
}
