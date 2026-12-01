package com.kjh.auth.adapter.in.web;

import com.kjh.auth.adapter.in.web.vo.CaregiverSignupRequestVo;
import com.kjh.auth.adapter.in.web.vo.LoginIdCheckRequestVo;
import com.kjh.auth.adapter.in.web.vo.LoginRequestVo;
import com.kjh.auth.adapter.in.web.vo.NicknameCheckRequestVo;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.core.MethodParameter;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;
import tools.jackson.databind.ObjectMapper;
import java.util.Map;
import java.util.function.Function;

public final class AuthRequestArgumentResolver implements HandlerMethodArgumentResolver {
    private static final Map<Class<?>, Function<Map<String, Object>, ?>> BODY_TYPES = Map.of(
            CaregiverSignupRequestVo.class, CaregiverSignupRequestVo::from,
            LoginRequestVo.class, LoginRequestVo::from,
            LoginIdCheckRequestVo.class, LoginIdCheckRequestVo::from,
            NicknameCheckRequestVo.class, NicknameCheckRequestVo::from);

    private final JsonObjectBodyReader reader;

    public AuthRequestArgumentResolver(ObjectMapper json) {
        this.reader = new JsonObjectBodyReader(json);
    }

    @Override
    public boolean supportsParameter(MethodParameter parameter) {
        return BODY_TYPES.containsKey(parameter.getParameterType());
    }

    @Override
    public Object resolveArgument(MethodParameter parameter, ModelAndViewContainer container,
            NativeWebRequest request, WebDataBinderFactory binder) {
        return reader.read(request.getNativeRequest(HttpServletRequest.class), BODY_TYPES.get(parameter.getParameterType()));
    }
}
