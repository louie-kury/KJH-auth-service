package com.kjh.auth.signup.adapter.out.http;

import com.kjh.auth.account.domain.Nickname;
import com.kjh.auth.account.domain.ProfileSetupStatus;
import com.kjh.auth.signup.application.exception.NicknameLookupUnavailableException;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.anything;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.headerDoesNotExist;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withNoContent;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class GatewayMemberProfileAdapterTest {
    private static final String UUID = "550e8400-e29b-41d4-a716-446655440000";
    private static final String KEY = "dedicated-local-test-service-key-12345";
    private final RestClient.Builder builder = RestClient.builder().baseUrl("https://gateway.example.test");
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
    private final GatewayMemberProfileAdapter gateway = new GatewayMemberProfileAdapter(builder.build(), KEY, true);

    @Test
    void createsViaGatewayUsingOnlyTheDedicatedServiceCredential() {
        server.expect(requestTo("https://gateway.example.test/member-service/api/internal/profiles/" + UUID))
                .andExpect(method(HttpMethod.POST)).andExpect(header("X-Auth-Service-Key", KEY))
                .andExpect(headerDoesNotExist("Authorization")).andExpect(headerDoesNotExist("X-Internal-Token"))
                .andExpect(content().json("{\"nickname\":\"초코보호자\"}"))
                .andRespond(withStatus(HttpStatus.CREATED));
        assertThat(gateway.create(UUID, "초코보호자")).isEqualTo(ProfileSetupStatus.COMPLETED);
        server.verify();
    }

    @Test
    void confirmsAnExistingUuidFrom204WithoutReplacingTheProfile() {
        server.expect(anything()).andExpect(method(HttpMethod.POST)).andRespond(withNoContent());
        assertThat(gateway.create(UUID, "Changed")).isEqualTo(ProfileSetupStatus.COMPLETED);
    }

    @Test
    void onlyTheContractedConflictAllowsChoosingAnotherNickname() {
        server.expect(anything()).andRespond(withStatus(HttpStatus.CONFLICT)
                .contentType(MediaType.APPLICATION_JSON).body("""
                        {"code":409,"errorCode":"NICKNAME_ALREADY_EXISTS","message":"사용 중입니다."}
                        """));
        assertThat(gateway.create(UUID, "Used")).isEqualTo(ProfileSetupStatus.NICKNAME_CONFLICT);
    }

    @Test
    void missingProfileStaysPendingWhenCreateDoesNotConfirmIt() {
        for (HttpStatus status : new HttpStatus[]{HttpStatus.FORBIDDEN, HttpStatus.UNAUTHORIZED,
                HttpStatus.SERVICE_UNAVAILABLE, HttpStatus.INTERNAL_SERVER_ERROR, HttpStatus.OK, HttpStatus.FOUND}) {
            server.expect(method(HttpMethod.POST)).andRespond(withStatus(status));
            server.expect(method(HttpMethod.GET)).andRespond(withStatus(HttpStatus.NOT_FOUND));
            assertThat(gateway.create(UUID, "Used")).isEqualTo(ProfileSetupStatus.PENDING);
            server.reset();
        }
    }

    @Test
    void existingProfileCompletesAfterTheCreateResponseIsLost() {
        server.expect(method(HttpMethod.POST)).andRespond(withException(new IOException("simulated lost response")));
        server.expect(requestTo("https://gateway.example.test/member-service/api/internal/profiles/" + UUID))
                .andExpect(method(HttpMethod.GET)).andExpect(header("X-Auth-Service-Key", KEY))
                .andRespond(withNoContent());
        assertThat(gateway.create(UUID, "Used")).isEqualTo(ProfileSetupStatus.COMPLETED);
        server.verify();
    }

    @Test
    void queriesTheMemberAuthorityAndRejectsMalformedOrUnavailableResults() {
        server.expect(requestTo("https://gateway.example.test/member-service/api/internal/nicknames/availability"
                        + "?nickname=Hello"))
                .andExpect(method(HttpMethod.GET)).andExpect(header("X-Auth-Service-Key", KEY))
                .andRespond(withSuccess("{\"code\":200,\"data\":{\"available\":false}}", MediaType.APPLICATION_JSON));
        assertThat(gateway.exists(new Nickname("Hello"))).isTrue();
        server.reset();
        server.expect(anything()).andRespond(withSuccess("{\"code\":200,\"data\":{}}", MediaType.APPLICATION_JSON));
        assertThatThrownBy(() -> gateway.exists(new Nickname("Hello")))
                .isInstanceOf(NicknameLookupUnavailableException.class);
    }

    @Test
    void missingConfigurationNeverCallsAnUntrustedDefaultDestination() {
        var unconfigured = new GatewayMemberProfileAdapter(builder.build(), "", false);
        assertThat(unconfigured.create(UUID, "Hello")).isEqualTo(ProfileSetupStatus.PENDING);
        assertThatThrownBy(() -> unconfigured.exists(new Nickname("Hello")))
                .isInstanceOf(NicknameLookupUnavailableException.class);
        server.verify();
    }
}
