package com.smartedu.modules.system_monitoring.repository;

import java.time.LocalDateTime;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.smartedu.modules.system_monitoring.entity.ActivityLog;

public interface ActivityLogRepository
        extends JpaRepository<ActivityLog, Long> {

    List<ActivityLog> findByCreatedAtBetweenOrderByCreatedAtDesc(
            LocalDateTime from,
            LocalDateTime to
    );

    List<ActivityLog> findAllByOrderByCreatedAtDesc();

    @Query("""
            SELECT log FROM ActivityLog log
            WHERE (:fromInclusive IS NULL OR log.createdAt >= :fromInclusive)
              AND (:toExclusive IS NULL OR log.createdAt < :toExclusive)
            ORDER BY log.createdAt DESC
            """)
    List<ActivityLog> findWithinDateRange(
            @Param("fromInclusive") LocalDateTime fromInclusive,
            @Param("toExclusive") LocalDateTime toExclusive);
}
