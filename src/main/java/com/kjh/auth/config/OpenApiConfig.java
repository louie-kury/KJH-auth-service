package com.kjh.auth.config;

import com.kjh.auth.login.adapter.in.web.docs.JwksApiDocumentation;
import com.kjh.auth.login.adapter.in.web.docs.LoginApiDocumentation;
import com.kjh.auth.login.adapter.in.web.docs.LogoutApiDocumentation;
import com.kjh.auth.login.adapter.in.web.docs.RefreshApiDocumentation;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.Paths;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springdoc.core.models.MethodAttributes;
import org.springdoc.core.service.OperationService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;

import java.util.Locale;
import java.util.Map;

@Configuration(proxyBeanMethods = false)
class OpenApiConfig {
    @Bean
    OpenAPI authOpenApi() {
        return new OpenAPI().info(new Info()
                .title("KJH Auth API")
                .description("회원가입, 이메일 인증, 로그인 및 로그아웃을 제공하는 인증 서비스 API입니다."))
                .components(new Components()
                        .addResponses("RequestBodyTooLarge", errorResponse(413, "REQUEST_BODY_TOO_LARGE",
                                "실제 읽은 본문이 16 KiB를 초과합니다.", "요청 내용이 너무 깁니다. 내용을 줄여 다시 시도해 주세요."))
                        .addResponses("UnsupportedMediaType", errorResponse(415, "UNSUPPORTED_MEDIA_TYPE",
                                "Content-Type 누락 또는 application/json이 아닙니다.", "요청 형식이 올바르지 않습니다. 다시 시도해 주세요."))
                        .addResponses("InternalServerError", errorResponse(500, "INTERNAL_SERVER_ERROR",
                                "예상하지 못한 내부 오류입니다.", "일시적으로 요청을 처리할 수 없습니다. 잠시 후 다시 시도해 주세요.")));
    }

    @Bean
    OpenApiCustomizer authDocumentation(ObjectProvider<OperationService> operationService,
            @Value("${auth.login.jwt.enabled:false}") boolean loginEnabled, Environment environment) {
        return openApi -> {
            if (openApi.getPaths() == null) {
                openApi.setPaths(new Paths());
            }
            if (!loginEnabled) {
                var attributes = new MethodAttributes("application/json", "application/json",
                        new String[0], new String[0], new String[0], null, Locale.getDefault());
                var login = new io.swagger.v3.oas.models.Operation().operationId("login").addTagsItem("login-controller");
                var logout = new io.swagger.v3.oas.models.Operation().operationId("logout")
                        .addTagsItem("logout-controller");
                var refresh = new io.swagger.v3.oas.models.Operation().operationId("refresh")
                        .addTagsItem("refresh-controller");
                var jwks = new io.swagger.v3.oas.models.Operation().operationId("jwks").addTagsItem("jwks-controller");
                var parser = operationService.getObject();
                parser.parse(LoginApiDocumentation.class.getAnnotation(io.swagger.v3.oas.annotations.Operation.class),
                        login, openApi, attributes);
                parser.parse(JwksApiDocumentation.class.getAnnotation(io.swagger.v3.oas.annotations.Operation.class),
                        jwks, openApi, attributes);
                parser.parse(LogoutApiDocumentation.class.getAnnotation(io.swagger.v3.oas.annotations.Operation.class),
                        logout, openApi, attributes);
                parser.parse(RefreshApiDocumentation.class.getAnnotation(io.swagger.v3.oas.annotations.Operation.class),
                        refresh, openApi, attributes);
                openApi.getPaths().putIfAbsent("/api/auth/login", new PathItem().post(login));
                openApi.getPaths().putIfAbsent("/api/auth/logout", new PathItem().post(logout));
                openApi.getPaths().putIfAbsent("/api/auth/refresh", new PathItem().post(refresh));
                openApi.getPaths().putIfAbsent("/.well-known/jwks.json", new PathItem().get(jwks));
            }
            if (environment.acceptsProfiles(Profiles.of("docker"))) {
                openApi.getPaths().remove("/.well-known/jwks.json");
            }
        };
    }

    private static ApiResponse errorResponse(int status, String errorCode, String description, String message) {
        return new ApiResponse().description(errorCode + ": " + description)
                .content(new Content().addMediaType("application/json", new MediaType()
                        .schema(new Schema<>().$ref("#/components/schemas/ErrorResponse"))
                        .example(Map.of("code", status, "errorCode", errorCode, "message", message))));
    }
}
