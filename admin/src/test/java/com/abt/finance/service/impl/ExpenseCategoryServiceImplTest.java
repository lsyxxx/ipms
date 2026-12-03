package com.abt.finance.service.impl;

import com.abt.finance.entity.ExpenseCategory;
import com.abt.finance.model.ExpenseApprovalRouteOption;
import com.abt.finance.repository.ExpenseCategoryRepository;
import com.abt.sys.exception.BusinessException;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** 费用分类审批路径兼容性和逻辑删除回归测试。 */
class ExpenseCategoryServiceImplTest {

    private final ExpenseCategoryRepository repository = mock(ExpenseCategoryRepository.class);
    private final ExpenseCategoryServiceImpl service = new ExpenseCategoryServiceImpl(repository);

    @Test
    void deleteKeepsRecordAndApprovalRoute() {
        ExpenseCategory existing = category();
        existing.setApprovalRouteCode("DAILY");
        existing.setApprovalRouteName("日常费用");
        when(repository.findForUpdate(existing.getId())).thenReturn(Optional.of(existing));

        service.delete(existing.getId());

        assertTrue(existing.isDeleted());
        assertEquals("DAILY", existing.getApprovalRouteCode());
        assertEquals("日常费用", existing.getApprovalRouteName());
        verify(repository, never()).deleteById(existing.getId());
    }

    @Test
    void editingWithoutRouteFieldsPreservesExistingRoute() {
        ExpenseCategory existing = category();
        existing.setApprovalRouteCode("DAILY");
        existing.setApprovalRouteName("日常费用");
        when(repository.findForUpdate(existing.getId())).thenReturn(Optional.of(existing));

        ExpenseCategory saved = service.save(category());

        assertEquals("DAILY", saved.getApprovalRouteCode());
        assertEquals("日常费用", saved.getApprovalRouteName());
    }

    @Test
    void editingWithTwoEmptyRouteFieldsClearsExistingRoute() {
        ExpenseCategory existing = category();
        existing.setApprovalRouteCode("DAILY");
        existing.setApprovalRouteName("日常费用");
        when(repository.findForUpdate(existing.getId())).thenReturn(Optional.of(existing));
        ExpenseCategory request = category();
        request.setApprovalRouteCode("");
        request.setApprovalRouteName("");

        ExpenseCategory saved = service.save(request);

        assertNull(saved.getApprovalRouteCode());
        assertNull(saved.getApprovalRouteName());
    }

    @Test
    void editingDeletedCategoryFails() {
        ExpenseCategory request = category();
        when(repository.findForUpdate(request.getId())).thenReturn(Optional.empty());

        assertThrows(BusinessException.class, () -> service.save(request));
        verify(repository, never()).save(request);
    }

    @Test
    void unconfiguredApprovalRoutesReturnOneBlankOption() {
        ExpenseApprovalRouteOption daily = new ExpenseApprovalRouteOption("日常费用", "DAILY");
        when(repository.findApprovalRouteNames()).thenReturn(List.of(
                new ExpenseApprovalRouteOption(null, null), daily,
                new ExpenseApprovalRouteOption("", null), new ExpenseApprovalRouteOption("   ", null)
        ));

        assertEquals(List.of(daily, new ExpenseApprovalRouteOption("未设置", null)), service.findApprovalRouteNames());
    }

    @Test
    void fullyConfiguredRoutesDoNotAddBlankOption() {
        ExpenseApprovalRouteOption daily = new ExpenseApprovalRouteOption("日常费用", "DAILY");
        when(repository.findApprovalRouteNames()).thenReturn(List.of(daily));

        assertEquals(List.of(daily), service.findApprovalRouteNames());
    }

    private ExpenseCategory category() {
        ExpenseCategory category = new ExpenseCategory();
        category.setId("category-1");
        category.setCode("01");
        category.setName("办公用品费");
        return category;
    }
}
