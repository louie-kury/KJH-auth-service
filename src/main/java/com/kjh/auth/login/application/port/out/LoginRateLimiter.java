package com.kjh.auth.login.application.port.out;

public interface LoginRateLimiter {
    /** Records an allowed attempt and returns zero, or returns the wait time in seconds. */
    long retryAfterSeconds(String clientIp);

    final class UnavailableException extends RuntimeException {
        public UnavailableException() {
        }

        public UnavailableException(Throwable cause) {
            super(cause);
        }
    }
}
