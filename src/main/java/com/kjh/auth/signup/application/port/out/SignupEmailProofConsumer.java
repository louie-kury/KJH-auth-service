package com.kjh.auth.signup.application.port.out;

import com.kjh.auth.account.domain.Email;

public interface SignupEmailProofConsumer {
    // 증명을 검증하고 원래 만료 시각까지 한 요청의 소유권을 확보한다.
    boolean claim(Email email, byte[] proofHash, String owner);

    // 소유자가 일치할 때만 해제하며, 저장소 장애는 원래 가입 오류를 바꾸지 않는다.
    void release(byte[] proofHash, String owner);

    // 가입 커밋 후 호출하며, 저장소 삭제 장애는 가입 성공에 영향을 주지 않는다.
    void consume(Email email, byte[] proofHash, String owner);
}
