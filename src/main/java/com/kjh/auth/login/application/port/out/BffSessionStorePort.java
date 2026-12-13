package com.kjh.auth.login.application.port.out;

import com.kjh.auth.login.domain.BffSession;
import java.util.Optional;

public interface BffSessionStorePort {
    /** Creates only if the hashed key is absent and the absolute expiration has not passed. */
    boolean create(String sessionIdHash, BffSession session);

    Optional<BffSession> read(String sessionIdHash);

    void delete(String sessionIdHash);

    final class UnavailableException extends RuntimeException {
        public UnavailableException() {}

        public UnavailableException(Throwable cause) {
            super(cause);
        }
    }
}
