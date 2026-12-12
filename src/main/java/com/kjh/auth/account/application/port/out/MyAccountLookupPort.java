package com.kjh.auth.account.application.port.out;

import com.kjh.auth.account.application.port.in.dto.MyAccountResult;
import java.util.Optional;
import java.util.UUID;

public interface MyAccountLookupPort {
    /** Empty unless the account is ACTIVE and not withdrawn. Never reads the password hash. */
    Optional<MyAccountResult> findActive(UUID accountId);
}
