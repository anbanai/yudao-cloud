package cn.iocoder.yudao.module.trade.service.report;

import cn.iocoder.yudao.framework.security.core.service.SecurityFrameworkService;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.framework.test.core.ut.BaseMockitoUnitTest;
import cn.iocoder.yudao.module.trade.controller.admin.report.vo.TradeReportPageReqVO;
import cn.iocoder.yudao.module.trade.controller.admin.report.vo.TradeReportRowRespVO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderItemDO;
import cn.iocoder.yudao.module.trade.dal.mysql.order.TradeOrderItemMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.order.TradeOrderMapper;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

class TradeReportOrderLinksTest extends BaseMockitoUnitTest {
    @InjectMocks private TradeReportServiceImpl service;
    @Mock private TradeOrderMapper orders;
    @Mock private TradeOrderItemMapper items;
    @Mock private SecurityFrameworkService permissions;

    @ParameterizedTest
    @CsvSource({"10,false,true", "10,true,false", "10,true,true", "-1,true,true"})
    void reportOnlyExposesPermittedLinksOnInteractivePages(int pageSize, boolean canReadOrders, boolean canReadMembers) {
        var order = new TradeOrderDO().setId(1L).setNo("E1").setUserId(42L)
                .setStatus(10).setPayTime(LocalDateTime.now());
        when(orders.selectList(any())).thenReturn(new ArrayList<>(List.of(order)));
        when(items.selectListByOrderIdsAndTenant(Set.of(1L), 7L)).thenReturn(List.of(
                new TradeOrderItemDO().setOrderId(1L).setSpuId(2L).setCount(1)));
        if (pageSize > 0) {
            when(permissions.hasPermission("trade:order:query")).thenReturn(canReadOrders);
            if (canReadOrders) {
                when(permissions.hasPermission("member:user:query")).thenReturn(canReadMembers);
            }
        }
        var query = new TradeReportPageReqVO();
        query.setPageSize(pageSize);
        TenantContextHolder.setTenantId(7L);
        try {
            var row = service.getReportPage("picking", query).getList().get(0);
            assertThat(row.getQuantity()).isEqualTo(1);
            if (pageSize < 0 || !canReadOrders) {
                assertThat(row.getOrders()).isNullOrEmpty();
            } else {
                assertThat(row.getOrders()).containsExactly(new TradeReportRowRespVO.Order(1L, "E1", canReadMembers ? 42L : null));
            }
        } finally {
            TenantContextHolder.clear();
        }
    }
}
