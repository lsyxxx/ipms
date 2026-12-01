package com.abt.wf.repository;

import com.abt.wf.entity.WorkflowCopyConfig;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.Optional;

/** 财务抄送配置版本查询。 */
public interface WorkflowCopyConfigRepository extends JpaRepository<WorkflowCopyConfig, Long> {
    Optional<WorkflowCopyConfig> findFirstByProcessKeyAndEffectiveTimeLessThanEqualOrderByEffectiveTimeDescIdDesc(
            String processKey, LocalDateTime effectiveTime);
}
