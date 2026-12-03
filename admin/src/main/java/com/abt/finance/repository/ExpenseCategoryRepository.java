package com.abt.finance.repository;

import com.abt.finance.entity.ExpenseCategory;
import com.abt.finance.model.ExpenseApprovalRouteOption;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

/**
 * 费用分类数据访问
 */
public interface ExpenseCategoryRepository extends JpaRepository<ExpenseCategory, String>, JpaSpecificationExecutor<ExpenseCategory> {

    Optional<ExpenseCategory> findByCode(String code);

    Optional<ExpenseCategory> findByName(String name);

    Optional<ExpenseCategory> findByIdAndDeletedFalse(String id);


    @Query("""
            select new com.abt.finance.model.ExpenseApprovalRouteOption(e.approvalRouteName, min(e.approvalRouteCode))
            from ExpenseCategory e
            where e.deleted = false
            group by e.approvalRouteName
            order by e.approvalRouteName
            """)
    List<ExpenseApprovalRouteOption> findApprovalRouteNames();

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from ExpenseCategory e where e.id = :id and e.deleted = false")
    Optional<ExpenseCategory> findForUpdate(String id);

    @Query("select coalesce(max(e.sortNo), 0) from ExpenseCategory e where e.deleted = false")
    int findMaxSortNo();
}
