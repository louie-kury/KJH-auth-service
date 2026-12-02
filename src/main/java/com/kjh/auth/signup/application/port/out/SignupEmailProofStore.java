package com.kjh.auth.signup.application.port.out;

import com.kjh.auth.account.domain.Email;

public interface SignupEmailProofStore {

    void save(Email email, byte[] proofHash);

    void revoke(byte[] proofHash);
}
