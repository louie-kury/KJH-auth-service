package com.kjh.auth.signup.adapter.out.http;

import com.kjh.auth.account.domain.Nickname;
import com.kjh.auth.account.domain.ProfileSetupStatus;
import com.kjh.auth.signup.application.exception.NicknameLookupUnavailableException;
import com.kjh.auth.signup.application.port.out.MemberProfilePort;
import com.kjh.auth.signup.application.port.out.NicknameLookupPort;
import com.kjh.auth.withdrawal.application.port.out.MemberWithdrawalPort;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.util.UUID;

public final class GatewayMemberProfileAdapter implements MemberProfilePort, NicknameLookupPort,
        MemberWithdrawalPort {
    private final RestClient client;
    private final String serviceKey;
    private final boolean configured;

    public GatewayMemberProfileAdapter(RestClient client, String serviceKey, boolean configured) {
        this.client = client;
        this.serviceKey = serviceKey;
        this.configured = configured;
    }

    @Override
    public boolean withdrawProfile(UUID accountId) {
        if (!configured) {
            return false;
        }
        try {
            return client.delete().uri("/member-service/api/internal/profiles/{uuid}", accountId.toString())
                    .header("X-Auth-Service-Key", serviceKey).retrieve().toBodilessEntity()
                    .getStatusCode().value() == 204;
        } catch (RestClientException exception) {
            // An uncertain response stays pending; Member must accept the same UUID again.
            return false;
        }
    }

    @Override
    public ProfileSetupStatus create(String accountUuid, String nickname, String loginId) {
        if (!configured) {
            return ProfileSetupStatus.PENDING;
        }
        String uuid = UUID.fromString(accountUuid).toString();
        try {
            var response = client.post().uri("/member-service/api/internal/profiles/{uuid}", uuid)
                    .header("X-Auth-Service-Key", serviceKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new CreateProfileRequest(nickname, loginId)).retrieve().toBodilessEntity();
            int status = response.getStatusCode().value();
            if (status == 201 || status == 204) {
                return ProfileSetupStatus.COMPLETED;
            }
        } catch (RestClientResponseException exception) {
            if (exception.getStatusCode().value() == 409) {
                try {
                    GatewayError error = exception.getResponseBodyAs(GatewayError.class);
                    if (error != null && "NICKNAME_ALREADY_EXISTS".equals(error.errorCode())) {
                        return ProfileSetupStatus.NICKNAME_CONFLICT;
                    }
                } catch (RestClientException ignored) {
                    // An unknown response must not allow changing an uncertain create's nickname.
                }
            }
            if (isDefiniteRejection(exception.getStatusCode().value())) {
                return profileExists(uuid) ? ProfileSetupStatus.COMPLETED : ProfileSetupStatus.REJECTED;
            }
        } catch (RestClientException exception) {
            // The profile may already be stored if the response was lost.
        }
        return profileExists(uuid) ? ProfileSetupStatus.COMPLETED : ProfileSetupStatus.PENDING;
    }

    // Only Member's verdict on the request body is definite; other 4xx come from Gateway or key setup
    // and must stay pending so fixing the configuration recovers every account.
    private static boolean isDefiniteRejection(int status) {
        return status == 400 || status == 409;
    }

    @Override
    public boolean profileExists(String accountUuid) {
        if (!configured) {
            return false;
        }
        String uuid = UUID.fromString(accountUuid).toString();
        try {
            var response = client.get().uri("/member-service/api/internal/profiles/{uuid}", uuid)
                    .header("X-Auth-Service-Key", serviceKey).retrieve().toBodilessEntity();
            int status = response.getStatusCode().value();
            return status == 200 || status == 204;
        } catch (RestClientException exception) {
            return false;
        }
    }

    @Override
    public boolean exists(Nickname nickname) {
        if (!configured) {
            throw new NicknameLookupUnavailableException();
        }
        try {
            var response = client.get().uri(builder -> builder
                    .path("/member-service/api/internal/nicknames/availability")
                    .queryParam("nickname", nickname.value()).build())
                    .header("X-Auth-Service-Key", serviceKey).retrieve().toEntity(AvailabilityResponse.class);
            AvailabilityResponse body = response.getBody();
            if (response.getStatusCode().value() != 200 || body == null || body.code() != 200
                    || body.data() == null || body.data().available() == null) {
                throw new NicknameLookupUnavailableException();
            }
            return !body.data().available();
        } catch (RestClientException exception) {
            throw new NicknameLookupUnavailableException();
        }
    }

    // A social account's null loginId is sent as an explicit null, not omitted.
    public record CreateProfileRequest(String nickname, String loginId) {
    }

    public record GatewayError(String errorCode) {
    }

    public record AvailabilityResponse(int code, Availability data) {
    }

    public record Availability(Boolean available) {
    }
}
