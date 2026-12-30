package com.abt.sys.repository;

import com.abt.common.model.User;
import com.abt.sys.model.entity.EmployeeInfo;
import com.abt.wf.model.EmployeeSignatureDTO;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.Collection;
import java.util.List;

public interface EmployeeRepository extends JpaRepository<EmployeeInfo, String> {

    /** 只筛选在职和账号启用状态，不额外限制部门状态。 */
    @Query("select new com.abt.sys.model.entity.EmployeeInfo(u.id, e.id, e.name, e.dept) " +
            "from EmployeeInfo e join TUser u on u.empnum = e.jobNumber " +
            "where e.isExit = false and u.status = 0")
    List<EmployeeInfo> findApprovalReminderRecipients();

    /** 按用户 ID 查询在职、启用的抄送收件人。 */
    @Query("""
            select new com.abt.sys.model.entity.EmployeeInfo(u.id, e.id, e.name, e.dept)
            from EmployeeInfo e join TUser u on u.empnum = e.jobNumber
            where e.isExit = false and u.status = 0 and u.id in :userIds
            """)
    List<EmployeeInfo> findActiveWorkflowCopyRecipients(Collection<String> userIds);

    /**
     * 根据工号查询用户
     * @param jobNumber 用户工号
     */
    EmployeeInfo findByJobNumber(String jobNumber);

    List<EmployeeInfo> findByCompanyAndIsActive(String company, String isActive);

    @Query("select new com.abt.sys.model.entity.EmployeeInfo(u.id, e.id, e.name, e.dept) from EmployeeInfo e left join TUser u on u.empnum = e.jobNumber where e.isExit = :isExit")
    List<EmployeeInfo> findByIsExit(boolean isExit);

//    @Query("select e from EmployeeInfo e where e.isActive = '1'")
//    List<EmployeeInfo> findAllSalaryEnabled();
//
//    @Query("select new com.abt.sys.model.entity.EmployeeInfo(e, u.id) from EmployeeInfo e left join TUser u on u.empnum = e.jobNumber where u.id = :userid")
//    List<EmployeeInfo> findAllByUserid(String userid);

    @Query("select distinct e.company from EmployeeInfo e")
    List<String> findDistinctGroup();

//    @Query("SELECT e FROM EmployeeInfo e JOIN FETCH e.department where e.jobNumber = :jobNumber order by e.jobNumber")
//    List<EmployeeInfo> findWithDeptByJobNumber(String jobNumber);

    @Query("""
        SELECT e FROM EmployeeInfo e 
        LEFT JOIN Org o on e.dept = o.id 
        order by e.jobNumber 
""")
    List<EmployeeInfo> findAllWithDept();

    @Query("select e from EmployeeInfo e " +
            "left join fetch e.department d " +
            "left join fetch e.tUser u " +
            "where d.status = 0 " +
            "and u.status = 0 " +
            "and e.isExit = false " +
            "order by d.cascadeId, u.empnum asc")
    List<EmployeeInfo> findAllEnabledDeptUsers();


    @Query("select e from EmployeeInfo e " +
            "inner join fetch TUser u on e.jobNumber = u.empnum " +
            "where u.id = :userid")
    EmployeeInfo findOneByUserid(String userid);


    @Query("select e from EmployeeInfo e " +
            "left join fetch e.department d " +
            "left join fetch e.tUser u " +
            "where 1=1 " +
            "and (:query is null or :query = '' or e.jobNumber like %:query% or e.name like %:query% or e.position like %:query%) " +
            "and (:deptId is null or :deptId = '' or e.dept = :deptId ) " +
            "and (:status is null or u.status = :status) " +
            "and (:exist is null or e.isExit = :exist) " +
            "order by e.jobNumber asc "
    )
    Page<EmployeeInfo> findByQuery(String query, Boolean exist, int status, String deptId, Pageable pageable);


    /**
     * 副总及部门经理
     */
    @Query("select e from EmployeeInfo e left join Org o on o.id = e.dept  where (e.position like '%副总经理%' or e.position like '%部门经理%') and e.isExit = false order by e.jobNumber")
    List<EmployeeInfo> findDCEOs();

    /**
     * 查询部门经理
     */
    @Query("select e from EmployeeInfo e left join fetch e.department where e.position = '部门经理' and e.isExit = false order by e.jobNumber")
    List<EmployeeInfo> findDms();

    /**
     * 仅投影工号/归属/部门名，不加载 EmployeeInfo 实体，避免触发 tUser([User])、userSignature(u_sig) 的 OneToOne 查询
     */
    @Query("select e.jobNumber, e.company, o.name from EmployeeInfo e left join Org o on e.dept = o.id where e.jobNumber in :jobNumbers")
    List<Object[]> findJobCompanyDeptNameByJobNumbers(Collection<String> jobNumbers);

    @Query("select e.dept from EmployeeInfo e where e.jobNumber = :jobNumber")
    String findDeptIdByJobNumber(String jobNumber);

    long countByJobNumber(@Size(max = 255) @NotNull String jobNumber);

    List<EmployeeInfo> findByPosition(String position);
}
