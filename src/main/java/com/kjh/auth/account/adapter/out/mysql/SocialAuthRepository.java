package com.kjh.auth.account.adapter.out.mysql;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface SocialAuthRepository extends JpaRepository<SocialAuthEntity, Long> {
    @Query("""
            select social from SocialAuthEntity social join fetch social.account
            where social.provider = :provider and social.providerId = :providerId
            """)
    Optional<SocialAuthEntity> findLink(@Param("provider") String provider, @Param("providerId") String providerId);

    @Query("""
            select count(social) > 0 from SocialAuthEntity social
            where social.account.id = :accountId and social.provider = :provider and social.providerId = :providerId
            """)
    boolean linked(@Param("accountId") Long accountId, @Param("provider") String provider,
            @Param("providerId") String providerId);

    @Query("select count(social) > 0 from SocialAuthEntity social where social.account.id = :accountId")
    boolean existsForAccount(@Param("accountId") Long accountId);

    @Modifying(flushAutomatically = true)
    @Query("delete from SocialAuthEntity social where social.account.id = :accountId")
    int deleteByAccountId(@Param("accountId") Long accountId);
}
