package com.kjh.auth.common.adapter.in.web;

import com.kjh.auth.common.adapter.in.web.dto.ErrorResponse;
import com.kjh.auth.common.adapter.in.web.dto.FieldError;
import com.kjh.auth.signup.application.exception.CaregiverSignupException;
import com.kjh.auth.signup.application.exception.EmailVerificationException;
import com.kjh.auth.login.application.exception.LoginException;
import com.kjh.auth.login.application.exception.SessionInactiveException;
import com.kjh.auth.login.application.port.out.SessionStorePort;
import com.kjh.auth.signup.application.exception.LoginIdLookupUnavailableException;
import com.kjh.auth.signup.application.exception.NicknameLookupUnavailableException;
import com.kjh.auth.signup.domain.exception.InvalidBirthDateException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import java.util.List;

@RestControllerAdvice
public class GlobalExceptionHandler {
    private static final Logger LOGGER = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(ValidationException.class)
    public ResponseEntity<ErrorResponse> invalidInput(ValidationException exception) {
        return error(EmailVerificationErrorCode.VALIDATION_FAILED, exception.details, 0);
    }

    @ExceptionHandler(InvalidBirthDateException.class)
    public ResponseEntity<ErrorResponse> invalidBirthDate() {
        return error(EmailVerificationErrorCode.VALIDATION_FAILED,
                List.of(new FieldError("birthDate", EmailVerificationErrorCode.BIRTH_DATE_MESSAGE)), 0);
    }

    @ExceptionHandler(UnsupportedBodyException.class)
    public ResponseEntity<ErrorResponse> unsupportedBody() {
        return error(EmailVerificationErrorCode.UNSUPPORTED_MEDIA_TYPE, null, 0);
    }

    @ExceptionHandler(RequestBodyTooLargeException.class)
    public ResponseEntity<ErrorResponse> requestBodyTooLarge() {
        return ResponseEntity.status(413).body(
                new ErrorResponse(413, "REQUEST_BODY_TOO_LARGE", "요청 내용이 너무 깁니다. 내용을 줄여 다시 시도해 주세요.", null));
    }

    @ExceptionHandler(EmailVerificationException.class)
    public ResponseEntity<ErrorResponse> verificationError(EmailVerificationException exception) {
        return error(EmailVerificationErrorCode.from(exception.error()), null, exception.retryAfterSeconds());
    }

    @ExceptionHandler({LoginIdLookupUnavailableException.class, NicknameLookupUnavailableException.class})
    public ResponseEntity<ErrorResponse> availabilityLookupUnavailable() {
        return error(EmailVerificationErrorCode.SERVICE_UNAVAILABLE, null, 0);
    }

    @ExceptionHandler(SessionStorePort.UnavailableException.class)
    public ResponseEntity<ErrorResponse> sessionUnavailable() {
        return error(EmailVerificationErrorCode.SERVICE_UNAVAILABLE, null, 0);
    }

    @ExceptionHandler(SessionInactiveException.class)
    public ResponseEntity<ErrorResponse> sessionInactive(SessionInactiveException exception) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(new ErrorResponse(401,
                exception.reason().name(), "로그인 세션이 종료되었습니다. 다시 로그인해 주세요.", null));
    }

    @ExceptionHandler(LoginException.class)
    public ResponseEntity<ErrorResponse> loginError(LoginException exception) {
        return switch (exception.error()) {
            case INVALID_CREDENTIALS -> ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(new ErrorResponse(
                    401, exception.error().name(), "아이디 또는 비밀번호를 확인해 주세요.", null));
            case SOCIAL_AUTHENTICATION_FAILED -> ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(new ErrorResponse(
                    401, exception.error().name(), "소셜 로그인에 실패했습니다. 다시 시도해 주세요.", null));
            case SOCIAL_EMAIL_REQUIRED -> ResponseEntity.status(HttpStatus.BAD_REQUEST).body(new ErrorResponse(
                    400, exception.error().name(), "인증된 이메일 제공에 동의해야 소셜 로그인을 사용할 수 있습니다.", null));
            case SOCIAL_EMAIL_ALREADY_REGISTERED -> ResponseEntity.status(HttpStatus.CONFLICT).body(new ErrorResponse(
                    409, exception.error().name(), "이미 가입된 이메일입니다. 기존 계정으로 로그인해 주세요.", null));
            case SERVICE_UNAVAILABLE -> error(EmailVerificationErrorCode.SERVICE_UNAVAILABLE, null, 0);
        };
    }

    @ExceptionHandler(CaregiverSignupException.class)
    public ResponseEntity<ErrorResponse> caregiverSignupError(CaregiverSignupException exception) {
        var error = exception.error();
        return switch (error) {
            case SERVICE_UNAVAILABLE -> error(EmailVerificationErrorCode.SERVICE_UNAVAILABLE, null, 0);
            case EMAIL_VERIFICATION_PROOF_INVALID -> ResponseEntity.badRequest().body(new ErrorResponse(
                    400, error.name(), "이메일 인증을 확인할 수 없습니다. 이메일을 다시 인증해 주세요.", null));
            case EMAIL_VERIFICATION_EMAIL_MISMATCH -> ResponseEntity.badRequest().body(new ErrorResponse(
                    400, error.name(), "가입 이메일이 인증한 이메일과 다릅니다. 인증한 이메일로 수정하거나 변경한 이메일로 다시 인증해 주세요.", null));
            case LOGIN_ID_ALREADY_EXISTS -> signupConflict(error, "이미 사용 중인 아이디입니다. 다른 아이디를 입력해 주세요.");
            case NICKNAME_ALREADY_EXISTS -> signupConflict(error, "이미 사용 중인 닉네임입니다. 다른 닉네임을 입력해 주세요.");
            case EMAIL_ALREADY_EXISTS -> signupConflict(error, "이미 사용 중인 이메일입니다. 다른 이메일을 입력해 주세요.");
        };
    }

    private static ResponseEntity<ErrorResponse> signupConflict(CaregiverSignupException.Error error, String message) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(new ErrorResponse(409, error.name(), message, null));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> unexpected(Exception exception) {
        if (exception instanceof org.springframework.web.ErrorResponse response) {
            return ResponseEntity.status(response.getStatusCode()).headers(response.getHeaders()).body(
                    new ErrorResponse(response.getStatusCode().value(), "HTTP_ERROR", "요청을 처리할 수 없습니다.", null));
        }
        LOGGER.error("Unexpected request processing failure ({})", exception.getClass().getSimpleName());
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(
                new ErrorResponse(500, "INTERNAL_SERVER_ERROR", "일시적으로 요청을 처리할 수 없습니다. 잠시 후 다시 시도해 주세요.", null));
    }

    private static ResponseEntity<ErrorResponse> error(EmailVerificationErrorCode error,
            List<FieldError> details, long retryAfterSeconds) {
        ResponseEntity.BodyBuilder response = ResponseEntity.status(error.status());
        if (error.status() == HttpStatus.TOO_MANY_REQUESTS) {
            response.header(HttpHeaders.RETRY_AFTER, Long.toString(retryAfterSeconds));
        }
        return response.body(new ErrorResponse(error.status().value(), error.name(), error.message(), details));
    }
}
