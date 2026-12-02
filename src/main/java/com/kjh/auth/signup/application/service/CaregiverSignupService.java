package com.kjh.auth.signup.application.service;

import com.kjh.auth.signup.application.exception.CaregiverSignupException;
import com.kjh.auth.signup.application.exception.CaregiverSignupException.Error;
import com.kjh.auth.signup.application.port.in.CaregiverSignupUseCase;
import com.kjh.auth.signup.application.port.in.dto.CaregiverSignupCommand;
import com.kjh.auth.signup.application.port.in.dto.CaregiverSignupResult;
import com.kjh.auth.signup.application.port.out.CaregiverAccountStore;
import com.kjh.auth.common.application.port.out.PasswordHashPort;
import com.kjh.auth.signup.application.port.out.SignupEmailProofConsumer;
import com.kjh.auth.account.domain.Account;
import com.kjh.auth.signup.domain.CaregiverSignupFields;

import java.time.Clock;
import java.time.LocalDate;
import java.util.UUID;

public final class CaregiverSignupService implements CaregiverSignupUseCase {
    private final SignupEmailProofConsumer proofs;
    private final PasswordHashPort passwords;
    private final CaregiverAccountStore accounts;
    private final Clock clock;

    public CaregiverSignupService(SignupEmailProofConsumer proofs, PasswordHashPort passwords,
            CaregiverAccountStore accounts, Clock clock) {
        this.proofs = proofs;
        this.passwords = passwords;
        this.accounts = accounts;
        this.clock = clock;
    }

    @Override
    public CaregiverSignupResult signup(CaregiverSignupCommand command) {
        LocalDate birthDate = CaregiverSignupFields.birthDate(command.birthDate(), LocalDate.now(clock));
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
                    command.gender(), birthDate, command.address());
            result = accounts.save(account, command.loginId(), command.nickname(), passwords.hash(command.password()));
        } catch (RuntimeException exception) {
            proofs.release(proofHash, owner);
            throw exception;
        }
        proofs.consume(command.email(), proofHash, owner);
        return result;
    }
}
