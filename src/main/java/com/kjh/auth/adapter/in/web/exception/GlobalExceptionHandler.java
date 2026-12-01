package com.kjh.auth.adapter.in.web.exception;

import com.kjh.auth.adapter.in.web.mapper.CaregiverSignupWebMapper;
import com.kjh.auth.adapter.in.web.vo.ErrorResponseVo;
import com.kjh.auth.adapter.in.web.vo.FieldErrorResponseVo;
import com.kjh.auth.application.exception.CaregiverSignupException;
import com.kjh.auth.application.exception.EmailVerificationException;
import com.kjh.auth.application.exception.LoginException;
import com.kjh.auth.application.exception.LoginIdLookupUnavailableException;
import com.kjh.auth.application.exception.NicknameLookupUnavailableException;
import com.kjh.auth.domain.exception.InvalidBirthDateException;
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
    public ResponseEntity<ErrorResponseVo> invalidInput(ValidationException exception) {
        return error(EmailVerificationErrorCode.VALIDATION_FAILED, exception.details, 0);
    }

    @ExceptionHandler(InvalidBirthDateException.class)
    public ResponseEntity<ErrorResponseVo> invalidBirthDate() {
        return error(EmailVerificationErrorCode.VALIDATION_FAILED,
                List.of(new FieldErrorResponseVo("birthDate", CaregiverSignupWebMapper.BIRTH_DATE_MESSAGE)), 0);
    }

    @ExceptionHandler(UnsupportedBodyException.class)
    public ResponseEntity<ErrorResponseVo> unsupportedBody() {
        return error(EmailVerificationErrorCode.UNSUPPORTED_MEDIA_TYPE, null, 0);
    }

    @ExceptionHandler(RequestBodyTooLargeException.class)
    public ResponseEntity<ErrorResponseVo> requestBodyTooLarge() {
        return ResponseEntity.status(413).body(
                new ErrorResponseVo(413, "REQUEST_BODY_TOO_LARGE", "요청 본문은 16 KiB 이하여야 합니다.", null));
    }

    @ExceptionHandler(UntrustedSourceException.class)
    public ResponseEntity<ErrorResponseVo> untrustedSource() {
        return error(EmailVerificationErrorCode.REQUEST_SOURCE_UNTRUSTED, null, 0);
    }

    @ExceptionHandler(EmailVerificationException.class)
    public ResponseEntity<ErrorResponseVo> verificationError(EmailVerificationException exception) {
        return error(EmailVerificationErrorCode.from(exception.error()), null, exception.retryAfterSeconds());
    }

    @ExceptionHandler({LoginIdLookupUnavailableException.class, NicknameLookupUnavailableException.class})
    public ResponseEntity<ErrorResponseVo> availabilityLookupUnavailable() {
        return error(EmailVerificationErrorCode.SERVICE_UNAVAILABLE, null, 0);
    }

    @ExceptionHandler(LoginException.class)
    public ResponseEntity<ErrorResponseVo> loginError(LoginException exception) {
        return switch (exception.error()) {
            case INVALID_CREDENTIALS -> ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(new ErrorResponseVo(
                    401, exception.error().name(), "아이디 또는 비밀번호를 확인해 주세요.", null));
            case RATE_LIMITED -> error(EmailVerificationErrorCode.RATE_LIMITED, null, exception.retryAfterSeconds());
            case SERVICE_UNAVAILABLE -> error(EmailVerificationErrorCode.SERVICE_UNAVAILABLE, null, 0);
        };
    }

    @ExceptionHandler(CaregiverSignupException.class)
    public ResponseEntity<ErrorResponseVo> caregiverSignupError(CaregiverSignupException exception) {
        var error = exception.error();
        return switch (error) {
            case SERVICE_UNAVAILABLE -> error(EmailVerificationErrorCode.SERVICE_UNAVAILABLE, null, 0);
            case EMAIL_VERIFICATION_PROOF_INVALID -> ResponseEntity.badRequest().body(new ErrorResponseVo(
                    400, error.name(), "이메일 인증 증명값이 유효하지 않습니다. 다시 인증해 주세요.", null));
            case EMAIL_VERIFICATION_EMAIL_MISMATCH -> ResponseEntity.badRequest().body(new ErrorResponseVo(
                    400, error.name(), "가입 이메일이 인증한 이메일과 다릅니다. 인증한 이메일로 수정하거나 변경한 이메일로 다시 인증해 주세요.", null));
            case LOGIN_ID_ALREADY_EXISTS -> signupConflict(error, "이미 사용 중인 아이디입니다.");
            case NICKNAME_ALREADY_EXISTS -> signupConflict(error, "이미 사용 중인 닉네임입니다.");
            case EMAIL_ALREADY_EXISTS -> signupConflict(error, "이미 사용 중인 이메일입니다.");
        };
    }

    private static ResponseEntity<ErrorResponseVo> signupConflict(CaregiverSignupException.Error error, String message) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(new ErrorResponseVo(409, error.name(), message, null));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponseVo> unexpected(Exception exception) {
        if (exception instanceof org.springframework.web.ErrorResponse response) {
            return ResponseEntity.status(response.getStatusCode()).headers(response.getHeaders()).body(
                    new ErrorResponseVo(response.getStatusCode().value(), "HTTP_ERROR", "요청을 처리할 수 없습니다.", null));
        }
        LOGGER.error("Unexpected request processing failure ({})", exception.getClass().getSimpleName());
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(
                new ErrorResponseVo(500, "INTERNAL_SERVER_ERROR", "일시적으로 요청을 처리할 수 없습니다.", null));
    }

    private static ResponseEntity<ErrorResponseVo> error(EmailVerificationErrorCode error,
            List<FieldErrorResponseVo> details, long retryAfterSeconds) {
        ResponseEntity.BodyBuilder response = ResponseEntity.status(error.status());
        if (error.status() == HttpStatus.TOO_MANY_REQUESTS) {
            response.header(HttpHeaders.RETRY_AFTER, Long.toString(retryAfterSeconds));
        }
        return response.body(new ErrorResponseVo(error.status().value(), error.name(), error.message(), details));
    }
}
