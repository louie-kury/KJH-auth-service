package com.kjh.auth.adapter.in.web.controller;

import com.kjh.auth.adapter.in.web.mapper.AvailabilityWebMapper;
import com.kjh.auth.adapter.in.web.vo.AvailabilityResponseVo;
import com.kjh.auth.adapter.in.web.vo.NicknameCheckRequestVo;
import com.kjh.auth.adapter.in.web.vo.SuccessResponseVo;
import com.kjh.auth.application.port.in.query.NicknameAvailabilityUseCase;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public final class NicknameAvailabilityController {
    private final NicknameAvailabilityUseCase availability;
    private final AvailabilityWebMapper mapper;

    public NicknameAvailabilityController(NicknameAvailabilityUseCase availability, AvailabilityWebMapper mapper) {
        this.availability = availability;
        this.mapper = mapper;
    }

    @PostMapping("/api/auth/signup/nickname/check")
    public SuccessResponseVo<AvailabilityResponseVo> check(NicknameCheckRequestVo request) {
        boolean available = availability.isAvailable(mapper.toNickname(request));
        return new SuccessResponseVo<>(200, new AvailabilityResponseVo(available));
    }

}
