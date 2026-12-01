package com.kjh.auth.adapter.in.web.controller;

import com.kjh.auth.adapter.in.web.SignupEmailRequestArgumentResolver;
import com.kjh.auth.adapter.in.web.mapper.SignupEmailWebMapper;
import com.kjh.auth.adapter.in.web.vo.EmailCodeRequestVo;
import com.kjh.auth.adapter.in.web.vo.EmailProofRevocationRequestVo;
import com.kjh.auth.adapter.in.web.vo.EmailVerificationRequestVo;
import com.kjh.auth.adapter.in.web.vo.EmailVerificationResponseVo;
import com.kjh.auth.adapter.in.web.vo.SuccessResponseVo;
import com.kjh.auth.application.port.in.command.SignupEmailVerificationUseCase;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth/signup/email")
public final class SignupEmailVerificationController {

    private final SignupEmailWebMapper mapper;

    private final SignupEmailVerificationUseCase verification;

    public SignupEmailVerificationController(SignupEmailVerificationUseCase verification, SignupEmailWebMapper mapper) {
        this.verification = verification;
        this.mapper = mapper;
    }

    @PostMapping(path = "/code")
    public ResponseEntity<SuccessResponseVo<Void>> send(EmailCodeRequestVo body,
            @RequestAttribute(SignupEmailRequestArgumentResolver.CLIENT_IP) String ip) {
        verification.sendCode(mapper.toEmail(body), ip);
        return ResponseEntity.accepted().body(new SuccessResponseVo<>(202, null));
    }

    @PostMapping(path = "/verify")
    public ResponseEntity<SuccessResponseVo<EmailVerificationResponseVo>> verify(EmailVerificationRequestVo body) {
        String proof = verification.verifyCode(mapper.toEmail(body), body.code());
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new SuccessResponseVo<>(200, new EmailVerificationResponseVo(proof)));
    }

    @PostMapping(path = "/proof/revoke")
    public ResponseEntity<SuccessResponseVo<Void>> revokeProof(EmailProofRevocationRequestVo body) {
        verification.revokeProof(mapper.toProof(body));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new SuccessResponseVo<>(200, null));
    }

}
