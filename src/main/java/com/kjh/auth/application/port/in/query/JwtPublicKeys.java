package com.kjh.auth.application.port.in.query;

import java.util.Map;

public interface JwtPublicKeys {
    Map<String, Object> publicJwks();
}
