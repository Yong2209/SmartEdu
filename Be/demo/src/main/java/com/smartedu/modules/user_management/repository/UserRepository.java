package com.smartedu.modules.user_management.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.EntityGraph;

import com.smartedu.modules.user_management.entity.User;

public interface UserRepository extends JpaRepository<User, Long> {

    @EntityGraph(attributePaths = "role")
    Optional<User> findByUsername(String username);

    @EntityGraph(attributePaths = "role")
    Optional<User> findByEmail(String email);

    Optional<User> findByStudentCode(String studentCode);

    boolean existsByUsername(String username);

    boolean existsByEmail(String email);

    boolean existsByStudentCode(String studentCode);

    List<User> findByEmailContainingIgnoreCaseOrStudentCodeContainingIgnoreCase(
            String email,
            String studentCode
    );

    List<User> findAllByOrderByCreatedAtDesc();

    long countByRole_Code(String roleCode);

    long countByAccountStatusIgnoreCase(String accountStatus);

    Optional<User> findById(Long id);
    
}
