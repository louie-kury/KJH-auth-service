package com.kjh.auth.recovery.application.port.out;

import com.kjh.auth.account.domain.Email;
import java.util.Optional;

public interface RecoveryAccountLookup {
    Optional<String> findLoginId(Email email);
}
