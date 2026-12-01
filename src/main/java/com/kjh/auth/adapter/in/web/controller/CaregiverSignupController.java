package com.kjh.auth.adapter.in.web.controller;

import com.kjh.auth.adapter.in.web.mapper.CaregiverSignupWebMapper;
import com.kjh.auth.adapter.in.web.vo.CaregiverSignupRequestVo;
import com.kjh.auth.adapter.in.web.vo.CaregiverSignupResponseVo;
import com.kjh.auth.adapter.in.web.vo.SuccessResponseVo;
import com.kjh.auth.application.port.in.command.CaregiverSignupUseCase;
import com.kjh.auth.application.port.in.dto.CaregiverSignupResult;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.Clock;
import java.time.LocalDate;

@RestController
public final class CaregiverSignupController {
    private final CaregiverSignupWebMapper mapper;
    private final CaregiverSignupUseCase signup;
    private final Clock clock;

    public CaregiverSignupController(CaregiverSignupUseCase signup, CaregiverSignupWebMapper mapper, Clock clock) {
        this.signup = signup;
        this.mapper = mapper;
        this.clock = clock;
    }

    @PostMapping("/api/auth/signup/caregiver")
    @ResponseStatus(HttpStatus.CREATED)
    public SuccessResponseVo<CaregiverSignupResponseVo> signup(CaregiverSignupRequestVo request) {
        CaregiverSignupResult result = signup.signup(mapper.toCommand(request, LocalDate.now(clock)));
        return new SuccessResponseVo<>(201, mapper.toResponse(result));
    }
}
