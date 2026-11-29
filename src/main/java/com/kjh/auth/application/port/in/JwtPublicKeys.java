package com.kjh.auth.application.port.in;

import java.util.Map;

public interface JwtPublicKeys {
    Map<String, Object> publicJwks();
}
