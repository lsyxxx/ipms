package com.abt.wf.repository;

import com.abt.wf.entity.WorkflowCopyConfigUser;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/** 财务抄送配置人员明细查询。 */
public interface WorkflowCopyConfigUserRepository extends JpaRepository<WorkflowCopyConfigUser, Long> {
    List<WorkflowCopyConfigUser> findByMainIdOrderById(Long mainId);
}
