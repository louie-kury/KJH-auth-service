package com.kjh.auth.signup.adapter.in.web;

import com.kjh.auth.common.adapter.in.web.ClientIp;
import com.kjh.auth.common.adapter.in.web.JsonObjectBodyReader;
import com.kjh.auth.common.adapter.in.web.ValidationException;
import com.kjh.auth.common.adapter.in.web.UntrustedSourceException;
import com.kjh.auth.common.adapter.in.web.EmailVerificationErrorCode;

import com.kjh.auth.signup.adapter.in.web.docs.SignupEmailCodeApiDocumentation;
import com.kjh.auth.signup.adapter.in.web.docs.SignupEmailVerifyApiDocumentation;
import com.kjh.auth.signup.adapter.in.web.docs.SignupEmailProofRevokeApiDocumentation;
import com.kjh.auth.common.adapter.in.web.dto.SuccessResponse;
import com.kjh.auth.common.adapter.in.web.dto.FieldError;

import com.kjh.auth.signup.application.port.in.SignupEmailVerificationUseCase;
import com.kjh.auth.account.domain.Email;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.CacheControl;


import org.springframework.http.ResponseEntity;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

@RestController
@RequestMapping("/api/auth/signup/email")
public final class SignupEmailVerificationController {

    private static final Pattern CODE = Pattern.compile("[0-9]{6}");

    private final SignupEmailVerificationUseCase verification;
    private final ClientIp clientIp;
    private final JsonObjectBodyReader bodyReader;

    public SignupEmailVerificationController(SignupEmailVerificationUseCase verification, ObjectMapper json,
            @Value("${auth.signup.email.trusted-gateway:}") String trustedGateway) {
        this.verification = verification;
        this.clientIp = new ClientIp(trustedGateway);
        this.bodyReader = new JsonObjectBodyReader(json);
    }

    @SignupEmailCodeApiDocumentation
    @PostMapping(path = "/code")
    public ResponseEntity<?> send(HttpServletRequest request) {
        String ip = clientIp.from(request);
        if (ip == null) {
            throw new UntrustedSourceException();
        }
        Fields fields = validate(bodyReader.read(request), false);
        verification.sendCode(fields.email(), ip);
        return ResponseEntity.accepted().body(new SuccessResponse(202, null));
    }

    @SignupEmailVerifyApiDocumentation
    @PostMapping(path = "/verify")
    public ResponseEntity<?> verify(HttpServletRequest request) {
        String ip = clientIp.from(request);
        if (ip == null) {
            throw new UntrustedSourceException();
        }
        verification.countVerificationRequest(ip);
        Fields fields = validate(bodyReader.read(request), true);
        String proof = verification.verifyCode(fields.email(), fields.code());
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new SuccessResponse(200, Map.of("emailVerificationProof", proof)));
    }

    @SignupEmailProofRevokeApiDocumentation
    @PostMapping(path = "/proof/revoke")
    public ResponseEntity<?> revokeProof(HttpServletRequest request) {
        if (clientIp.from(request) == null) {
            throw new UntrustedSourceException();
        }
        Object rawProof = bodyReader.read(request).get("emailVerificationProof");
        if (!(rawProof instanceof String proof)) {
            throw new ValidationException(List.of(
                    new FieldError("emailVerificationProof", "필수 항목을 입력해 주세요.")));
        }
        verification.revokeProof(proof);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new SuccessResponse(200, null));
    }

    private static Fields validate(Map<String, Object> body, boolean requiresCode) {
        List<FieldError> errors = new ArrayList<>();
        Email email = null;
        Object rawEmail = body.get("email");
        if (!(rawEmail instanceof String text)) {
            errors.add(new FieldError("email", EmailVerificationErrorCode.EMAIL_TYPE_MESSAGE));
        } else {
            try {
                email = new Email(text);
            } catch (IllegalArgumentException exception) {
                errors.add(new FieldError("email", EmailVerificationErrorCode.EMAIL_FORMAT_MESSAGE));
            }
        }
        String code = null;
        if (requiresCode) {
            Object rawCode = body.get("code");
            if (rawCode instanceof String text && CODE.matcher(text).matches()) {
                code = text;
            } else {
                errors.add(new FieldError("code", EmailVerificationErrorCode.CODE_FORMAT_MESSAGE));
            }
        }
        if (!errors.isEmpty()) {
            throw new ValidationException(List.copyOf(errors));
        }
        return new Fields(email, code);
    }

    private record Fields(Email email, String code) {
    }
}
