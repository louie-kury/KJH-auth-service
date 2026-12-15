package com.kjh.auth.signup.application.service;

import com.kjh.auth.account.domain.Nickname;
import com.kjh.auth.account.domain.ProfileSetupStatus;
import com.kjh.auth.login.application.port.out.LoginPasswordVerifier;
import com.kjh.auth.signup.application.exception.CaregiverSignupException;
import com.kjh.auth.signup.application.exception.CaregiverSignupException.Error;
import com.kjh.auth.signup.application.port.in.RetryMemberProfilesUseCase;
import com.kjh.auth.signup.application.port.in.dto.CaregiverSignupCommand;
import com.kjh.auth.signup.application.port.in.dto.CaregiverSignupResult;
import com.kjh.auth.signup.application.port.out.MemberProfilePort;
import com.kjh.auth.signup.application.port.out.ProfileSetupStore;
import com.kjh.auth.signup.application.port.out.ProfileSetupStore.Setup;

import java.util.Optional;

public final class MemberProfileSetupService implements RetryMemberProfilesUseCase {
    private static final int SOCIAL_NICKNAME_ATTEMPTS = 3;
    private final ProfileSetupStore store;
    private final MemberProfilePort member;
    private final LoginPasswordVerifier passwords;

    public MemberProfileSetupService(ProfileSetupStore store, MemberProfilePort member,
            LoginPasswordVerifier passwords) {
        this.store = store;
        this.member = member;
        this.passwords = passwords;
    }

    public Optional<CaregiverSignupResult> resume(CaregiverSignupCommand command) {
        return store.findUuidByLoginId(command.loginId().value()).map(uuid -> {
            CaregiverSignupResult result = store.updateLocked(uuid, setup -> {
                if (!setup.email().equals(command.email().value()) || !setup.active()
                        || setup.status() == ProfileSetupStatus.COMPLETED) {
                    throw new CaregiverSignupException(Error.LOGIN_ID_ALREADY_EXISTS);
                }
                if (!passwords.matches(command.password(), setup.passwordHash())) {
                    throw new CaregiverSignupException(Error.LOGIN_ID_ALREADY_EXISTS);
                }
                // Uncertain creates retain their original nickname until the result is confirmed.
                String nickname = setup.status() == ProfileSetupStatus.NICKNAME_CONFLICT
                        ? command.nickname().value() : setup.nickname();
                return setup.withProfile(nickname, member.create(uuid, nickname, setup.loginId()));
            });
            return requireProfileAccepted(result);
        });
    }

    public CaregiverSignupResult start(CaregiverSignupResult saved) {
        return requireProfileAccepted(retry(saved.uuid()));
    }

    public CaregiverSignupResult retry(String uuid) {
        return store.updateLocked(uuid, setup -> {
            if (!setup.active() || setup.status() != ProfileSetupStatus.PENDING) {
                return setup;
            }
            if (setup.loginId() == null) {
                return createSocialProfile(uuid, setup);
            }
            return setup.withProfile(setup.nickname(), member.create(uuid, setup.nickname(), setup.loginId()));
        });
    }

    // Social users never chose their nickname, so a conflict draws another one instead of blocking login.
    // A 409 is a definite rejection, so changing the nickname cannot orphan a stored profile.
    private Setup createSocialProfile(String uuid, Setup setup) {
        String nickname = setup.nickname();
        for (int attempt = 1; ; attempt++) {
            ProfileSetupStatus status = member.create(uuid, nickname, null);
            if (status == ProfileSetupStatus.REJECTED) {
                // Social users cannot resubmit signup, so the sweep keeps retrying instead.
                return setup.withProfile(nickname, ProfileSetupStatus.PENDING);
            }
            if (status != ProfileSetupStatus.NICKNAME_CONFLICT) {
                return setup.withProfile(nickname, status);
            }
            nickname = Nickname.random().value();
            if (attempt == SOCIAL_NICKNAME_ATTEMPTS) {
                // Stay pending so the retry sweep continues with the new nickname.
                return setup.withProfile(nickname, ProfileSetupStatus.PENDING);
            }
        }
    }

    @Override
    public RetryBatch retryAfter(long afterId, long upperId, int limit) {
        long sweepUpperId = upperId == 0 ? store.pendingUpperId() : upperId;
        var pending = store.pendingAfter(afterId, sweepUpperId, limit);
        long nextId = afterId;
        int failures = 0;
        for (var account : pending) {
            nextId = account.id();
            try {
                retry(account.uuid());
            } catch (CaregiverSignupException exception) {
                failures++;
            }
        }
        boolean sweepComplete = pending.size() < limit || nextId >= sweepUpperId;
        return new RetryBatch(sweepComplete ? 0 : nextId, sweepComplete ? 0 : sweepUpperId, failures);
    }

    private static CaregiverSignupResult requireProfileAccepted(CaregiverSignupResult result) {
        if (result.profileSetupStatus() == ProfileSetupStatus.NICKNAME_CONFLICT) {
            // Throw after commit so the conflict survives a restart.
            throw new CaregiverSignupException(Error.NICKNAME_ALREADY_EXISTS);
        }
        if (result.profileSetupStatus() == ProfileSetupStatus.REJECTED) {
            // Member refused the create; resubmitting the same signup resumes it.
            throw new CaregiverSignupException(Error.SERVICE_UNAVAILABLE);
        }
        return result;
    }
}
