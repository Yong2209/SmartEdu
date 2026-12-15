package com.smartedu.modules.user_management.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.EntityGraph;

import com.smartedu.modules.user_management.entity.User;

public interface UserRepository extends JpaRepository<User, Long> {

    @EntityGraph(attributePaths = "role")
    Optional<User> findByUsername(String username);

    @EntityGraph(attributePaths = "role")
    @Query("select u from User u where u.email = ?1 and u.accountStatus <> 'DELETED'")
    Optional<User> findByEmail(String email);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where u.email = ?1 and u.accountStatus <> 'DELETED'")
    Optional<User> findForEmailVerification(String email);

    Optional<User> findByStudentCode(String studentCode);

    // Match the original email, not the current role. Never override an explicit pending status.
    @Query(value = """
            SELECT COUNT(*) FROM dbo.activity_logs a
            WHERE a.entity_type = 'USER' AND a.entity_id = :userId
              AND a.action_code = 'ADMIN_USER_CREATED' AND a.actor_user_id IS NOT NULL
              AND LOWER(JSON_VALUE(a.detail, '$.email')) = LOWER(:email)
              AND NOT EXISTS (
                  SELECT 1 FROM dbo.activity_logs b
                  WHERE b.entity_type = 'USER' AND b.entity_id = a.entity_id AND b.id > a.id
                    AND ((b.action_code = 'ADMIN_USER_STATUS_CHANGED' AND JSON_VALUE(b.detail, '$.to') = 'PENDING')
                      OR (b.action_code = 'ADMIN_USER_UPDATED' AND LOWER(JSON_VALUE(b.detail, '$.email')) <> LOWER(:email)))
              )
            """, nativeQuery = true)
    long adminApprovals(@Param("userId") Long userId, @Param("email") String email);

    boolean existsByUsername(String username);

    boolean existsByEmail(String email);

    boolean existsByStudentCode(String studentCode);

    List<User> findByEmailContainingIgnoreCaseOrStudentCodeContainingIgnoreCase(
            String email,
            String studentCode
    );

    @Query("select u from User u where u.accountStatus <> 'DELETED' order by u.createdAt desc")
    List<User> findAllByOrderByCreatedAtDesc();

    long countByAccountStatusNot(String status);

    long countByRole_CodeAndAccountStatusNot(String roleCode, String status);

    long countByAccountStatusIgnoreCase(String accountStatus);

    Optional<User> findById(Long id);
    
}
