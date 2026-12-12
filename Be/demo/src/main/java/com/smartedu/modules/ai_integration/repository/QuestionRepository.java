package com.smartedu.modules.ai_integration.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.smartedu.modules.ai_integration.entity.Question;

import jakarta.persistence.LockModeType;

public interface QuestionRepository extends JpaRepository<Question, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select q from Question q where q.id = :id")
    Optional<Question> findByIdForUpdate(@Param("id") Long id);

    List<Question> findByQuestionSetIdAndQuestionStatusNotOrderByDisplayOrderAsc(
            Long questionSetId,
            String excludedStatus);

    List<Question> findByReplacesQuestionIdAndQuestionStatus(Long replacesQuestionId, String questionStatus);
}
