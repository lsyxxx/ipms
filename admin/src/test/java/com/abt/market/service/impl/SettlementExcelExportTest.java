package com.abt.market.service.impl;

import com.abt.market.entity.SettlementMain;
import com.abt.market.entity.SettlementSummary;
import com.abt.market.entity.TestItem;
import com.abt.testing.repository.EntrustRepository;
import com.abt.testing.repository.SampleRegistRepository;
import com.aspose.cells.Cells;
import com.aspose.cells.TextAlignmentType;
import com.aspose.cells.Workbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * 验证导出代码与结算模板的表头、样品名称填充和金额格式一致。
 */
class SettlementExcelExportTest {
    private final EntrustRepository entrustRepository = mock(EntrustRepository.class);
    private final SampleRegistRepository sampleRegistRepository = mock(SampleRegistRepository.class);
    private final SettlementServiceImpl service = new SettlementServiceImpl(null, null, null, null, null, null,
            entrustRepository, null, sampleRegistRepository, null, null, null);

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(service, "settlementTemplate", "template/settlement_template.xlsx");
    }

    @Test
    void exportsCenteredSummaryAndSampleNamesWithNumericPrices() throws Exception {
        SettlementMain main = settlement();
        TestItem namedItem = testItem("S001");
        namedItem.setSampleName("结算时的样品名称");
        main.setTestItems(new LinkedHashSet<>(List.of(namedItem, testItem("S002"))));

        Workbook workbook = export(main);
        Cells summary = workbook.getWorksheets().get("结算单").getCells();
        for (String address : List.of("A6", "B6", "F6", "A7", "B7", "F7")) {
            assertEquals(TextAlignmentType.CENTER, summary.get(address).getStyle().getHorizontalAlignment(), address);
            assertEquals(TextAlignmentType.CENTER, summary.get(address).getStyle().getVerticalAlignment(), address);
        }

        Cells details = workbook.getWorksheets().get("样品详情").getCells();
        assertEquals("井号", details.get("C2").getStringValue());
        assertEquals("样品名称", details.get("D2").getStringValue());
        assertEquals("检测项目", details.get("E2").getStringValue());
        assertEquals("单价", details.get("F2").getStringValue());
        assertEquals("结算时的样品名称", details.get("D3").getStringValue());
        assertEquals("", details.get("D4").getStringValue());
        assertEquals(1234.5, details.get("F3").getDoubleValue());
        assertEquals(4, details.get("F3").getStyle().getNumber());
        verifyNoInteractions(sampleRegistRepository);
    }

    @Test
    void emptySampleDetailsKeepsHeaderAndClearsTemplateMarkers() throws Exception {
        Cells details = export(settlement()).getWorksheets().get("样品详情").getCells();
        assertEquals("样品名称", details.get("D2").getStringValue());
        assertEquals(1, details.getMaxDataRow());
    }

    private Workbook export(SettlementMain main) throws Exception {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        service.createSettlementExcel(main, output);
        return new Workbook(new ByteArrayInputStream(output.toByteArray()));
    }

    private SettlementMain settlement() {
        SettlementSummary summary = new SettlementSummary();
        summary.setSortNo(1);
        summary.setCheckModuleName("孔隙度");
        summary.setEntrustId("P001");
        SettlementMain main = new SettlementMain();
        main.setClientName("测试客户");
        main.setSummaryTab(Set.of(summary));
        main.setTotalAmount(BigDecimal.ZERO);
        return main;
    }

    private TestItem testItem(String sampleNo) {
        TestItem item = new TestItem();
        item.setEntrustId("P001");
        item.setSampleNo(sampleNo);
        item.setWellNo("W001");
        item.setCheckModuleName("孔隙度");
        item.setPrice(new BigDecimal("1234.50"));
        return item;
    }
}
