package com.kjh.auth.signup.application.port.in;

public interface RetryMemberProfilesUseCase {
    RetryBatch retryAfter(long afterId, long upperId, int limit);

    record RetryBatch(long nextId, long upperId, int failures) {
    }
}
