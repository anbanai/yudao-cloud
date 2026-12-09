package cn.iocoder.yudao.module.trade.controller.admin.report;

import cn.iocoder.yudao.framework.common.pojo.PageParam;
import cn.iocoder.yudao.module.trade.controller.admin.report.vo.TradeReportPageReqVO;
import cn.iocoder.yudao.module.trade.service.report.TradeReportService;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class TradeReportPrintTest {

    private final TradeReportService service = mock(TradeReportService.class);
    private final MockMvc mvc;

    TradeReportPrintTest() {
        TradeReportController controller = new TradeReportController();
        ReflectionTestUtils.setField(controller, "tradeReportService", service);
        mvc = MockMvcBuilders.standaloneSetup(controller).build();
    }

    @ParameterizedTest
    @ValueSource(strings = {"reconciliation", "picking"})
    void testPrint_queriesAllRowsWithSubmittedFilters(String reportType) throws Exception {
        mvc.perform(get("/trade/report/{type}/print", reportType)
                        .param("productName", "茶叶").param("statuses", "20", "30"))
                .andExpect(status().isOk());

        ArgumentCaptor<TradeReportPageReqVO> query = ArgumentCaptor.forClass(TradeReportPageReqVO.class);
        verify(service).getReportPage(eq(reportType), query.capture());
        assertThat(query.getValue().getPageNo()).isEqualTo(1);
        assertThat(query.getValue().getPageSize()).isEqualTo(PageParam.PAGE_SIZE_NONE);
        assertThat(query.getValue().getProductName()).isEqualTo("茶叶");
        assertThat(query.getValue().getStatuses()).containsExactly(20, 30);
    }

    @ParameterizedTest
    @ValueSource(strings = {"reconciliation", "picking"})
    void testPage_rejectsNegativePageSize(String reportType) throws Exception {
        mvc.perform(get("/trade/report/{type}/page", reportType).param("pageSize", "-1"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }
}
