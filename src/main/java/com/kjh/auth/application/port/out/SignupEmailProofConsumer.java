package com.kjh.auth.application.port.out;

import com.kjh.auth.domain.model.Email;

public interface SignupEmailProofConsumer {
    boolean consume(Email email, byte[] proofHash);
}
