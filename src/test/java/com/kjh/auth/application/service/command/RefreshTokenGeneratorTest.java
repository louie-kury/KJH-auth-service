package com.kjh.auth.application.service.command;

import org.junit.jupiter.api.Test;

import java.security.MessageDigest;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.HexFormat;

import static java.nio.charset.StandardCharsets.US_ASCII;
import static org.assertj.core.api.Assertions.assertThat;

class RefreshTokenGeneratorTest {
    @Test
    void generatesDistinctTokensWithSevenDayExpiryAndStoresTheirDigestSeparately() throws Exception {
        Instant now = Instant.parse("2026-11-29T00:00:00Z");
        RefreshTokenGenerator generator = new RefreshTokenGenerator(Clock.fixed(now, ZoneOffset.UTC));
        var issued = generator.generate();
        var second = generator.generate();

        assertThat(issued.value()).isNotEqualTo(second.value());
        assertThat(Base64.getUrlDecoder().decode(issued.value())).hasSize(32);
        assertThat(issued.hash()).isEqualTo(HexFormat.of().formatHex(
                MessageDigest.getInstance("SHA-256").digest(issued.value().getBytes(US_ASCII))));
        assertThat(issued.expiresAt()).isEqualTo(Instant.parse("2026-12-06T00:00:00Z"));
        assertThat(issued.toString()).doesNotContain(issued.value(), issued.hash());
    }
}
