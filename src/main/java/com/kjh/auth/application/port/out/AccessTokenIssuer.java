package com.kjh.auth.application.port.out;

import java.util.UUID;

public interface AccessTokenIssuer {
    String issue(UUID accountUuid);

    final class UnavailableException extends RuntimeException {
        public UnavailableException(Throwable cause) {
            super(cause);
        }
    }
}
