package com.kjh.auth.login.application.port.in.dto;

import com.kjh.auth.login.domain.SocialProvider;

import java.util.Objects;

/** {@code providerAccountId} and {@code name} are optional values from the BFF's provider profile. */
public record SocialLoginCommand(SocialProvider provider, String providerAccessToken, String providerAccountId,
        String name) {
    public SocialLoginCommand {
        Objects.requireNonNull(provider);
        Objects.requireNonNull(providerAccessToken);
    }

    @Override
    public String toString() {
        return "SocialLoginCommand[provider=" + provider + "]";
    }
}
