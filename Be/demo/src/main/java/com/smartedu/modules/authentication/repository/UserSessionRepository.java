package com.smartedu.modules.authentication.repository;

import java.time.LocalDateTime;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.EntityGraph;

import com.smartedu.modules.authentication.entity.UserSession;

public interface UserSessionRepository extends JpaRepository<UserSession, Long> {

    @Transactional
    @Modifying
    @Query("update UserSession s set s.lastActivityAt = ?2, s.expiresAt = ?3 "
            + "where s.id = ?1 and s.revokedAt is null and s.expiresAt > ?2 and s.expiresAt < ?3")
    int extend(Long id, LocalDateTime now, LocalDateTime expires);

    @EntityGraph(attributePaths = {"user", "user.role"})
    Optional<UserSession> findByTokenHash(String tokenHash);

    void deleteByUserId(Long userId);

    List<UserSession> findByUserIdOrderByCreatedAtDesc(Long userId);
}
