package com.kjh.auth.recovery.application.port.out;

import com.kjh.auth.recovery.application.port.out.PasswordResetCodeStore.Grant;

public interface PasswordResetCommitPort {
    // Rechecks the account, revokes its sessions and commits the password before returning.
    void reset(Grant grant, String passwordHash);
}
