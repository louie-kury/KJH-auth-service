package com.kjh.auth.application.port.out;

import com.kjh.auth.domain.model.Email;

public interface SignupEmailProofConsumer {
    boolean isValid(Email email, byte[] proofHash);

    // 가입 커밋 후 호출하며, 저장소 삭제 장애는 가입 성공에 영향을 주지 않는다.
    void consume(Email email, byte[] proofHash);
}
