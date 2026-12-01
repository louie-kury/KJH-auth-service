package com.kjh.auth.adapter.in.web.controller;

import com.kjh.auth.adapter.in.web.mapper.AvailabilityWebMapper;
import com.kjh.auth.adapter.in.web.vo.AvailabilityResponseVo;
import com.kjh.auth.adapter.in.web.vo.LoginIdCheckRequestVo;
import com.kjh.auth.adapter.in.web.vo.SuccessResponseVo;
import com.kjh.auth.application.port.in.query.LoginIdAvailabilityUseCase;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public final class LoginIdAvailabilityController {
    private final LoginIdAvailabilityUseCase availability;
    private final AvailabilityWebMapper mapper;

    public LoginIdAvailabilityController(LoginIdAvailabilityUseCase availability, AvailabilityWebMapper mapper) {
        this.availability = availability;
        this.mapper = mapper;
    }

    @PostMapping("/api/auth/signup/login-id/check")
    public SuccessResponseVo<AvailabilityResponseVo> check(LoginIdCheckRequestVo request) {
        boolean available = availability.isAvailable(mapper.toLoginId(request));
        return new SuccessResponseVo<>(200, new AvailabilityResponseVo(available));
    }
}
