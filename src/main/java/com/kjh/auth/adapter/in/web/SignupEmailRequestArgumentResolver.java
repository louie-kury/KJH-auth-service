package com.kjh.auth.adapter.in.web;

import com.kjh.auth.adapter.in.web.exception.UntrustedSourceException;
import com.kjh.auth.adapter.in.web.vo.EmailCodeRequestVo;
import com.kjh.auth.adapter.in.web.vo.EmailProofRevocationRequestVo;
import com.kjh.auth.adapter.in.web.vo.EmailVerificationRequestVo;
import com.kjh.auth.application.port.in.command.SignupEmailVerificationUseCase;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.core.MethodParameter;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;
import tools.jackson.databind.ObjectMapper;

public final class SignupEmailRequestArgumentResolver implements HandlerMethodArgumentResolver {
    public static final String CLIENT_IP = "signupEmailClientIp";

    private final JsonObjectBodyReader reader;
    private final ClientIp clientIp;
    private final SignupEmailVerificationUseCase verification;

    public SignupEmailRequestArgumentResolver(ObjectMapper json, String trustedGateway,
            SignupEmailVerificationUseCase verification) {
        this.reader = new JsonObjectBodyReader(json);
        this.clientIp = new ClientIp(trustedGateway);
        this.verification = verification;
    }

    @Override
    public boolean supportsParameter(MethodParameter parameter) {
        Class<?> type = parameter.getParameterType();
        return type == EmailCodeRequestVo.class || type == EmailVerificationRequestVo.class
                || type == EmailProofRevocationRequestVo.class;
    }

    @Override
    public Object resolveArgument(MethodParameter parameter, ModelAndViewContainer container,
            NativeWebRequest webRequest, WebDataBinderFactory binder) {
        HttpServletRequest request = webRequest.getNativeRequest(HttpServletRequest.class);
        String ip = clientIp.from(request);
        if (ip == null) {
            throw new UntrustedSourceException();
        }
        if (parameter.getParameterType() == EmailVerificationRequestVo.class) {
            // 잘못된 본문도 검증 시도 횟수에 포함한다.
            verification.countVerificationRequest(ip);
            return reader.read(request, EmailVerificationRequestVo::from);
        }
        if (parameter.getParameterType() == EmailCodeRequestVo.class) {
            request.setAttribute(CLIENT_IP, ip);
            return reader.read(request, EmailCodeRequestVo::from);
        }
        return reader.read(request, EmailProofRevocationRequestVo::from);
    }
}
