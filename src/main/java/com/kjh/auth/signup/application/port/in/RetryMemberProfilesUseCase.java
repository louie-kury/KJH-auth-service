package com.kjh.auth.signup.application.port.in;

public interface RetryMemberProfilesUseCase {
    RetryBatch retryAfter(long afterId, int limit);

    record RetryBatch(long nextId, int failures) {
    }
}
