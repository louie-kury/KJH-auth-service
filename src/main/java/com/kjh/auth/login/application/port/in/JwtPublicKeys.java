package com.kjh.auth.login.application.port.in;

import java.util.Map;

public interface JwtPublicKeys {
    Map<String, Object> publicJwks();
}
