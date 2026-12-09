package com.kjh.auth.recovery.application.port.out;

import com.kjh.auth.account.domain.Email;
import com.kjh.auth.account.domain.LoginId;
import java.util.Optional;
import java.util.UUID;

public interface PasswordResetAccountLookup {
    Optional<UUID> find(LoginId loginId, Email email);
}
