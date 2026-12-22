package com.flyfish.aicenter.calllog;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.time.LocalDateTime;
import java.util.List;

public interface AiCallLogRepository extends JpaRepository<AiCallLogEntity, String>, JpaSpecificationExecutor<AiCallLogEntity> {

    /** 数据库列 success 是整型 1/0，按整数查询。 */
    Page<AiCallLogEntity> findBySuccess(int success, Pageable pageable);

    Page<AiCallLogEntity> findByScene(String scene, Pageable pageable);

    Page<AiCallLogEntity> findBySceneAndSuccess(String scene, int success, Pageable pageable);

    List<AiCallLogEntity> findTop8ByOrderByCreatedAtDesc();

    long countBySuccess(int success);

    long countByCreatedAtGreaterThanEqualAndCreatedAtLessThan(LocalDateTime start, LocalDateTime end);
}
