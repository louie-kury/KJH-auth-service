package com.kjh.auth.application.service;

import com.kjh.auth.application.exception.CaregiverSignupException;
import com.kjh.auth.application.exception.CaregiverSignupException.Error;
import com.kjh.auth.application.port.in.CaregiverSignupUseCase;
import com.kjh.auth.application.port.in.dto.CaregiverSignupCommand;
import com.kjh.auth.application.port.in.dto.CaregiverSignupResult;
import com.kjh.auth.application.port.out.CaregiverAccountStore;
import com.kjh.auth.application.port.out.PasswordHashPort;
import com.kjh.auth.application.port.out.SignupEmailProofConsumer;
import com.kjh.auth.domain.model.Account;

import java.util.UUID;

public final class CaregiverSignupService implements CaregiverSignupUseCase {
    private final SignupEmailProofConsumer proofs;
    private final PasswordHashPort passwords;
    private final CaregiverAccountStore accounts;

    public CaregiverSignupService(SignupEmailProofConsumer proofs, PasswordHashPort passwords,
            CaregiverAccountStore accounts) {
        this.proofs = proofs;
        this.passwords = passwords;
        this.accounts = accounts;
    }

    @Override
    public CaregiverSignupResult signup(CaregiverSignupCommand command) {
        String token = command.emailVerificationProof();
        if (!SignupEmailProofToken.isWellFormed(token)) {
            throw new CaregiverSignupException(Error.EMAIL_VERIFICATION_PROOF_INVALID);
        }
        byte[] proofHash = SignupEmailProofToken.digest(token);
        String owner = UUID.randomUUID().toString();
        if (!proofs.claim(command.email(), proofHash, owner)) {
            throw new CaregiverSignupException(Error.EMAIL_VERIFICATION_PROOF_INVALID);
        }
        CaregiverSignupResult result;
        try {
            Account account = Account.newCaregiver(command.email(), command.name(), command.phoneNumber(),
                    command.gender(), command.birthDate(), command.address());
            result = accounts.save(account, command.loginId(), command.nickname(), passwords.hash(command.password()));
        } catch (RuntimeException exception) {
            proofs.release(proofHash, owner);
            throw exception;
        }
        proofs.consume(command.email(), proofHash, owner);
        return result;
    }
}
