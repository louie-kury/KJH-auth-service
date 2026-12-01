package com.kjh.auth.adapter.out.redis;

import com.kjh.auth.adapter.in.web.AuthRequestArgumentResolver;
import com.kjh.auth.adapter.in.web.controller.LoginController;
import com.kjh.auth.adapter.in.web.exception.GlobalExceptionHandler;
import com.kjh.auth.adapter.in.web.mapper.LoginWebMapper;
import com.kjh.auth.adapter.out.redis.RedisSetFaultProxy.Fault;
import com.kjh.auth.adapter.out.redis.RedisSetFaultProxy.SetCommand;
import com.kjh.auth.application.port.out.LoginCredentialCommit;
import com.kjh.auth.application.service.command.LoginCredentialVerifier.VerifiedCredentials;
import com.kjh.auth.application.service.command.LoginCredentialVerifier;
import com.kjh.auth.application.service.command.LoginFinalization;
import com.kjh.auth.application.service.command.LoginService;
import com.kjh.auth.application.service.command.RefreshTokenGenerator;
import com.kjh.auth.domain.model.LoginId;

import io.lettuce.core.ClientOptions;
import io.lettuce.core.MaintNotificationsConfig;
import io.lettuce.core.RedisClient;
import io.lettuce.core.RedisURI;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.json.JsonMapper;

import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@EnabledIfEnvironmentVariable(named = "AUTH001_TEST_REDIS_PORT", matches = "[0-9]+")
class RedisRefreshTokenNoReplayIntegrationTests {
    private static final String PROXY_IP = "192.0.2.1";
    private static final String PASSWORD = "An example password";
    private static final LoginId LOGIN_ID = new LoginId("TestUser");
    private static final String REFRESH_KEY_PREFIX = "auth:login:refresh:";
    private static final RedisScript<Long> EXPIRY_MILLIS = RedisScript.of(
            "return redis.call('PEXPIRETIME', KEYS[1])", Long.class);

    @ParameterizedTest
    @EnumSource(Fault.class)
    void returns503WithoutReplayingTheFaultedSetAndThenUsesANewConnection(Fault fault) throws Exception {
        int redisPort = Integer.parseInt(System.getenv("AUTH001_TEST_REDIS_PORT"));
        var generator = new RefreshTokenGenerator(Clock.systemUTC());
        var firstToken = generator.generate();
        var secondToken = generator.generate();
        String firstKey = REFRESH_KEY_PREFIX + firstToken.hash();
        String secondKey = REFRESH_KEY_PREFIX + secondToken.hash();
        UUID account = UUID.randomUUID();
        var connectionFactory = new LettuceConnectionFactory("127.0.0.1", redisPort);
        connectionFactory.afterPropertiesSet();
        var redis = new StringRedisTemplate(connectionFactory);

        try (var proxy = new RedisSetFaultProxy(redisPort, firstKey, fault)) {
            RedisURI address = RedisURI.Builder.redis("127.0.0.1", proxy.port())
                    .withTimeout(Duration.ofSeconds(3)).build();
            var writer = RedisClient.create(address);
            writer.setOptions(ClientOptions.builder().autoReconnect(false)
                    .maintNotificationsConfig(MaintNotificationsConfig.disabled())
                    .disconnectedBehavior(ClientOptions.DisconnectedBehavior.REJECT_COMMANDS).build());
            try {
                var issued = mock(RefreshTokenGenerator.class);
                when(issued.generate()).thenReturn(firstToken, secondToken);
                var mvc = loginMvc(new RedisRefreshTokenStore(writer), issued, account);

                mvc.perform(loginRequest()).andExpect(status().isServiceUnavailable())
                        .andExpect(jsonPath("$.errorCode").value("SERVICE_UNAVAILABLE"))
                        .andExpect(jsonPath("$.data").doesNotHaveJsonPath())
                        .andExpect(jsonPath("$.accessToken").doesNotHaveJsonPath())
                        .andExpect(jsonPath("$.refreshToken").doesNotHaveJsonPath());
                proxy.firstFault().get(4, TimeUnit.SECONDS);
                assertThatExceptionOfType(TimeoutException.class)
                        .isThrownBy(() -> proxy.repeatedFaultKey().get(750, TimeUnit.MILLISECONDS));

                mvc.perform(loginRequest()).andExpect(status().isOk())
                        .andExpect(jsonPath("$.data.refreshToken").value(secondToken.value()));

                var commands = proxy.commands();
                assertThat(commands).extracting(SetCommand::key).containsExactly(firstKey, secondKey);
                assertThat(commands.get(0).forwarded()).isEqualTo(fault == Fault.AFTER_REDIS_OK);
                assertThat(commands.get(1).forwarded()).isTrue();
                assertThat(commands.get(0).connectionId()).isNotEqualTo(commands.get(1).connectionId());
                assertThat(redis.opsForValue().get(secondKey)).isEqualTo(account.toString());
                if (fault == Fault.AFTER_REDIS_OK) {
                    assertThat(redis.opsForValue().get(firstKey)).isEqualTo(account.toString());
                    assertThat(redis.execute(EXPIRY_MILLIS, List.of(firstKey)))
                            .isEqualTo(firstToken.expiresAt().toEpochMilli());
                } else {
                    assertThat(redis.hasKey(firstKey)).isFalse();
                }
            } finally {
                writer.shutdown();
            }
        } finally {
            try {
                redis.delete(List.of(firstKey, secondKey));
            } finally {
                connectionFactory.destroy();
            }
        }
    }

    private static MockMvc loginMvc(RedisRefreshTokenStore store, RefreshTokenGenerator generator, UUID account) {
        var credentials = mock(LoginCredentialVerifier.class);
        var verified = new VerifiedCredentials(12, account, "verified-test-hash", null);
        when(credentials.verify(LOGIN_ID, PASSWORD)).thenReturn(Optional.of(verified));
        LoginCredentialCommit database = accepted -> true;
        var finalization = new LoginFinalization(database, generator, store);
        var service = new LoginService(ip -> 0, credentials, uuid -> "test-access-token", finalization);
        return MockMvcBuilders.standaloneSetup(new LoginController(service, new LoginWebMapper(), PROXY_IP))
                .setCustomArgumentResolvers(new AuthRequestArgumentResolver(JsonMapper.builder().build()))
                .setControllerAdvice(new GlobalExceptionHandler()).build();
    }

    private static MockHttpServletRequestBuilder loginRequest() {
        return post("/api/auth/login").with(request -> {
            request.setRemoteAddr(PROXY_IP);
            return request;
        }).header("X-Client-IP", "203.0.113.9").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"loginId":"TestUser","password":"An example password"}
                        """);
    }
}
