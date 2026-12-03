package com.kjh.auth.login.adapter.in.web;

import com.kjh.auth.common.adapter.in.web.ClientIp;
import com.kjh.auth.common.adapter.in.web.UntrustedSourceException;

import jakarta.servlet.http.HttpServletRequest;

import java.math.BigInteger;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

final class LoginClientIp {
    private static final Pattern PREFIX_LENGTH = Pattern.compile("[0-9]{1,3}");
    private final List<TrustedNetwork> networks;

    LoginClientIp(String trustedPeers) {
        if (trustedPeers.isBlank()) {
            throw new IllegalArgumentException("Login trusted peer addresses are required");
        }
        List<TrustedNetwork> configured = new ArrayList<>();
        for (String entry : trustedPeers.split(",", -1)) {
            configured.add(TrustedNetwork.parse(entry.strip()));
        }
        this.networks = List.copyOf(configured);
    }

    String from(HttpServletRequest request) {
        byte[] peer = addressBytes(request.getRemoteAddr());
        if (peer == null || networks.stream().noneMatch(network -> network.contains(peer))) {
            throw new UntrustedSourceException();
        }

        String forwarded = ClientIp.forwardedIp(request);
        if (forwarded == null) {
            throw new UntrustedSourceException();
        }
        return forwarded;
    }

    private static byte[] addressBytes(String value) {
        String literal = ClientIp.literal(value);
        if (literal == null) {
            return null;
        }
        try {
            return InetAddress.getByName(literal).getAddress();
        } catch (UnknownHostException exception) {
            return null;
        }
    }

    private record TrustedNetwork(int addressLength, int hostBits, BigInteger prefix) {
        private static TrustedNetwork parse(String entry) {
            String[] parts = entry.split("/", -1);
            byte[] address = addressBytes(parts[0]);
            if (address == null || parts.length > 2
                    || (parts.length == 2 && !PREFIX_LENGTH.matcher(parts[1]).matches())) {
                throw new IllegalArgumentException("Login trusted peers must be IP literals or CIDR ranges");
            }
            int width = address.length * Byte.SIZE;
            int prefixLength = parts.length == 1 ? width : Integer.parseInt(parts[1]);
            if (prefixLength < 1 || prefixLength > width) {
                throw new IllegalArgumentException("Login trusted peer CIDR prefix must restrict the address range");
            }
            int hostBits = width - prefixLength;
            return new TrustedNetwork(address.length, hostBits, new BigInteger(1, address).shiftRight(hostBits));
        }

        private boolean contains(byte[] address) {
            return address.length == addressLength && prefix.equals(new BigInteger(1, address).shiftRight(hostBits));
        }
    }
}
