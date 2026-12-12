package com.kjh.auth.login.domain;

import java.util.Arrays;
import java.util.Optional;

public enum SocialProvider {
    KAKAO("kakao"),
    GOOGLE("google");

    private final String id;

    SocialProvider(String id) {
        this.id = id;
    }

    /** The next-auth provider id, also stored in {@code social_auth.provider}. */
    public String id() {
        return id;
    }

    public static Optional<SocialProvider> fromId(String id) {
        return Arrays.stream(values()).filter(provider -> provider.id.equals(id)).findFirst();
    }
}
