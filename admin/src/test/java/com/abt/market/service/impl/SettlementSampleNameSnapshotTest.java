package com.abt.market.service.impl;

import com.abt.market.entity.SettlementMain;
import com.abt.market.entity.StlmTestTemp;
import com.abt.market.entity.TestItem;
import com.abt.market.model.ImportSample;
import com.abt.market.repository.SettlementMainRepository;
import com.abt.market.repository.StlmSmryTempRepository;
import com.abt.market.repository.StlmTestTempRepository;
import com.abt.market.repository.TestItemRepository;
import com.abt.sys.exception.BusinessException;
import com.abt.testing.entity.Entrust;
import com.abt.testing.entity.SampleRegist;
import com.abt.testing.repository.EntrustRepository;
import com.abt.testing.repository.SampleRegistCheckModeuleItemRepository;
import com.abt.testing.repository.SampleRegistRepository;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** 验证结算明细新增、重新保存和导入暂存的样品名称快照。 */
class SettlementSampleNameSnapshotTest {
    private final SettlementMainRepository settlementRepository = mock(SettlementMainRepository.class);
    private final TestItemRepository testItemRepository = mock(TestItemRepository.class);
    private final EntrustRepository entrustRepository = mock(EntrustRepository.class);
    private final SampleRegistRepository sampleRepository = mock(SampleRegistRepository.class);
    private final SampleRegistCheckModeuleItemRepository checkModuleRepository = mock(SampleRegistCheckModeuleItemRepository.class);
    private final StlmTestTempRepository tempRepository = mock(StlmTestTempRepository.class);
    private final SettlementServiceImpl service = new SettlementServiceImpl(settlementRepository, null,
            testItemRepository, null, null, null, entrustRepository, null, sampleRepository,
            checkModuleRepository, mock(StlmSmryTempRepository.class), tempRepository);

    @Test
    void savePreservesExistingSnapshotsAndLooksUpNewRowsWithinTheirProject() {
        TestItem replaced = item("S001", "界面传入的新名称");
        TestItem unnamedHistory = item("S002", "登记表的当前名称");
        TestItem newNamed = item("S003", null);
        TestItem newUnnamed = item("S004", null);
        SettlementMain settlement = new SettlementMain();
        settlement.setId("settlement-test");
        settlement.setTestItems(Set.of(replaced, unnamedHistory, newNamed, newUnnamed));
        when(settlementRepository.save(settlement)).thenReturn(settlement);
        when(testItemRepository.findByMid(settlement.getId())).thenReturn(List.of(
                item("S001", "原快照"), item("S002", null)));
        when(sampleRepository.findByNewSampleNoInBatches(Set.of("S003", "S004"))).thenReturn(List.of(
                sample("P002", "S003", "其他项目的名称"), sample("P001", "S003", "新快照"),
                sample("P002", "S004", "属于其他项目")));

        service.save(settlement);

        assertEquals("原快照", replaced.getSampleName());
        assertNull(unnamedHistory.getSampleName());
        assertEquals("新快照", newNamed.getSampleName());
        assertNull(newUnnamed.getSampleName());
        verify(testItemRepository).saveAllAndFlush(settlement.getTestItems());
    }

    @Test
    void importKeepsNullableNamesAndMatchesTheProjectForDuplicateSampleNumbers() {
        Entrust project = new Entrust();
        project.setId("P001");
        when(entrustRepository.findByIdIn(Set.of("P001"))).thenReturn(List.of(project));
        when(checkModuleRepository.findExistingCheckModuleIds(Set.of("C001"))).thenReturn(List.of("C001"));
        when(sampleRepository.findByNewSampleNoInBatches(Set.of("S001", "S002"))).thenReturn(List.of(
                sample("P002", "S001", "其他项目的名称"), sample("P001", "S001", "暂存快照"),
                sample("P001", "S002", null)));
        when(tempRepository.saveAllAndFlush(any())).thenAnswer(invocation -> {
            List<StlmTestTemp> rows = invocation.getArgument(0);
            assertNull(rows.get(0).getId());
            assertEquals("暂存快照", rows.get(0).getSampleName());
            assertEquals("暂存快照", TestItem.from(rows.get(0), "settlement-test").getSampleName());
            assertNull(rows.get(1).getSampleName());
            return rows;
        });

        service.importBySamples(List.of(importRow("S001"), importRow("S002")));

        verify(tempRepository).saveAllAndFlush(any());
    }

    @Test
    void importRejectsMissingCheckModuleCodesBeforeWriting() {
        Entrust project = new Entrust();
        project.setId("P001");
        ImportSample missingCode = importRow("S001");
        missingCode.setCheckModuleId("C999");
        when(entrustRepository.findByIdIn(Set.of("P001"))).thenReturn(List.of(project));
        when(sampleRepository.findByNewSampleNoInBatches(Set.of("S001")))
                .thenReturn(List.of(sample("P001", "S001", null)));
        when(checkModuleRepository.findExistingCheckModuleIds(Set.of("C001", "C999")))
                .thenReturn(List.of("C001"));

        BusinessException exception = assertThrows(BusinessException.class,
                () -> service.importBySamples(List.of(importRow("S001"), missingCode)));

        assertTrue(exception.getMessage().contains("不存在: C999,"));
        verifyNoInteractions(tempRepository);
    }

    @Test
    void importRejectsSampleNumberRegisteredOnlyUnderAnotherProject() {
        Entrust project = new Entrust();
        project.setId("P001");
        when(entrustRepository.findByIdIn(Set.of("P001"))).thenReturn(List.of(project));
        when(checkModuleRepository.findExistingCheckModuleIds(Set.of("C001"))).thenReturn(List.of("C001"));
        when(sampleRepository.findByNewSampleNoInBatches(Set.of("S001")))
                .thenReturn(List.of(sample("P002", "S001", "其他项目的名称")));

        BusinessException exception = assertThrows(BusinessException.class,
                () -> service.importBySamples(List.of(importRow("S001"))));

        assertTrue(exception.getMessage().contains("项目“P001”下不存在检测编号“S001”"));
        verifyNoInteractions(tempRepository);
    }

    private TestItem item(String sampleNo, String sampleName) {
        TestItem item = new TestItem();
        item.setEntrustId("P001");
        item.setSampleNo(sampleNo);
        item.setCheckModuleId("C001");
        item.setSampleName(sampleName);
        return item;
    }

    private SampleRegist sample(String entrustId, String sampleNo, String sampleName) {
        SampleRegist sample = new SampleRegist();
        sample.setEntrustId(entrustId);
        sample.setNewSampleNo(sampleNo);
        sample.setSampleName(sampleName);
        return sample;
    }

    private ImportSample importRow(String sampleNo) {
        ImportSample row = new ImportSample();
        row.setProjectNo("P001");
        row.setSampleNo(sampleNo);
        row.setCheckModuleId("C001");
        return row;
    }
}
