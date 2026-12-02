package com.kjh.auth.login.adapter.in.web;

import com.kjh.auth.common.adapter.in.web.UntrustedSourceException;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class LoginClientIpTest {
    private final LoginClientIp clientIp = new LoginClientIp("192.0.2.1, 198.51.100.0/25, 2001:db8:1::/48");

    @Test
    void acceptsAnOverwrittenSingleClientIpFromFixedOrCidrPeer() {
        for (String peer : new String[]{"192.0.2.1", "198.51.100.127", "2001:db8:1::a"}) {
            MockHttpServletRequest request = requestFrom(peer);
            request.addHeader("X-Client-IP", "203.0.113.9");
            assertThat(clientIp.from(request)).isEqualTo("203.0.113.9");
        }
    }

    @Test
    void rejectsUntrustedPeersEvenWithAClaimedClientIp() {
        for (String peer : new String[]{"192.0.2.2", "198.51.100.128", "2001:db8:2::a"}) {
            MockHttpServletRequest request = requestFrom(peer);
            request.addHeader("X-Client-IP", "203.0.113.9");
            assertThatExceptionOfType(UntrustedSourceException.class).isThrownBy(() -> clientIp.from(request));
        }
    }

    @Test
    void rejectsMissingRepeatedOrNonLiteralClientIpFromTrustedPeer() {
        MockHttpServletRequest request = requestFrom("192.0.2.1");
        request.addHeader("X-Forwarded-For", "203.0.113.9");
        assertThatExceptionOfType(UntrustedSourceException.class).isThrownBy(() -> clientIp.from(request));

        request.addHeader("X-Client-IP", "203.0.113.9");
        request.addHeader("X-Client-IP", "203.0.113.10");
        assertThatExceptionOfType(UntrustedSourceException.class).isThrownBy(() -> clientIp.from(request));

        for (String value : new String[]{"203.0.113.9, 203.0.113.10", "localhost", "203.0.113.9:80"}) {
            MockHttpServletRequest invalid = requestFrom("192.0.2.1");
            invalid.addHeader("X-Client-IP", value);
            assertThatExceptionOfType(UntrustedSourceException.class).isThrownBy(() -> clientIp.from(invalid));
        }
    }

    @Test
    void rejectsEmptyAndNonLiteralPeerConfiguration() {
        assertThatIllegalArgumentException().isThrownBy(() -> new LoginClientIp(""));
        assertThatIllegalArgumentException().isThrownBy(() -> new LoginClientIp("gateway.example.test"));
        assertThatIllegalArgumentException().isThrownBy(() -> new LoginClientIp("192.0.2.0/33"));
    }

    @Test
    void rejectsPeerRangesThatWouldTrustEveryAddressInAnIpFamily() {
        assertThatIllegalArgumentException().isThrownBy(() -> new LoginClientIp("0.0.0.0/0"));
        assertThatIllegalArgumentException().isThrownBy(() -> new LoginClientIp("::/0"));
    }

    private static MockHttpServletRequest requestFrom(String peer) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr(peer);
        return request;
    }
}
