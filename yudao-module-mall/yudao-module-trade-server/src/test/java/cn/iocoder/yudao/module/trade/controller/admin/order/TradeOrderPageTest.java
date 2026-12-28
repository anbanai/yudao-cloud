package cn.iocoder.yudao.module.trade.controller.admin.order;

import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.module.member.api.user.MemberUserApi;
import cn.iocoder.yudao.module.trade.controller.admin.order.vo.TradeOrderPageReqVO;
import cn.iocoder.yudao.module.trade.controller.admin.order.vo.TradeOrderSubRespVO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderItemDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderSubDO;
import cn.iocoder.yudao.module.trade.service.logistics.LogisticsWaybillService;
import cn.iocoder.yudao.module.trade.service.order.TradeOrderQueryService;
import cn.iocoder.yudao.module.trade.service.order.TradeOrderUpdateService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletResponse;

import java.io.IOException;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class TradeOrderPageTest {

    @Mock
    private TradeOrderQueryService orderQueryService;
    @Mock
    private LogisticsWaybillService logisticsWaybillService;
    @Mock
    private MemberUserApi memberUserApi;
    @Mock
    private TradeOrderUpdateService updateService;
    @InjectMocks
    private TradeOrderController controller;

    @Test
    void filterOptionsDelegateMerchantScopeUsingOrderQueryPermission() throws Exception {
        var options = new cn.iocoder.yudao.module.trade.controller.admin.order.vo.TradeOrderFilterOptionsRespVO()
                .setMerchants(List.of()).setShippingCards(List.of());
        when(orderQueryService.getOrderFilterOptions(3L)).thenReturn(options);
        assertThat(controller.getOrderFilterOptions(3L).getCheckedData()).isSameAs(options);
        var permission = TradeOrderController.class.getMethod("getOrderFilterOptions", Long.class)
                .getAnnotation(org.springframework.security.access.prepost.PreAuthorize.class);
        assertThat(permission.value()).contains("trade:order:query");
    }

    @Test
    void reopenRequiresDedicatedOrderPermission() throws Exception {
        var permission = TradeOrderController.class.getMethod("reopenAfterSale", Long.class)
                .getAnnotation(org.springframework.security.access.prepost.PreAuthorize.class);
        assertThat(permission.value()).isEqualTo("@ss.hasPermission('trade:order:reopen-after-sale')");
        assertThat(controller.reopenAfterSale(8L).getCheckedData()).isTrue();
        verify(updateService).reopenAfterSale(8L);
    }

    @Test
    void pageAssociatesMerchantRemarksWithTheirOwnParentOrder() {
        TradeOrderPageReqVO request = new TradeOrderPageReqVO();
        List<TradeOrderDO> orders = List.of(new TradeOrderDO().setId(8L).setUserId(16L),
                new TradeOrderDO().setId(9L).setUserId(16L), new TradeOrderDO().setId(10L).setUserId(17L));
        when(orderQueryService.getOrderPage(request)).thenReturn(new PageResult<>(orders, 3L));
        when(orderQueryService.getOrderSubListByOrderIds(Set.of(8L, 9L, 10L))).thenReturn(List.of(
                new TradeOrderSubDO().setId(101L).setOrderId(8L).setMerchantName("甲")
                        .setBuyerRemark("周一送").setMerchantRemark("子单专用"),
                new TradeOrderSubDO().setId(102L).setOrderId(9L).setMerchantName("乙").setBuyerRemark("次日送"),
                new TradeOrderSubDO().setId(103L).setOrderId(8L).setMerchantName("丙").setBuyerRemark("留言丙")));

        when(updateService.getEditableMerchantRemarkSubOrderIds(eq(orders), anyList())).thenReturn(Set.of(101L));
        var rows = controller.getOrderPage(request).getCheckedData().getList();
        assertThat(rows.get(0).getSubOrders()).extracting(TradeOrderSubRespVO::getMerchantName,
                TradeOrderSubRespVO::getBuyerRemark).containsExactly(tuple("甲", "周一送"), tuple("丙", "留言丙"));
        assertThat(rows.get(0).getSubOrders()).extracting(TradeOrderSubRespVO::getMerchantRemark,
                TradeOrderSubRespVO::getMerchantRemarkEditable).containsExactly(tuple("子单专用", true), tuple(null, false));
        assertThat(rows.get(1).getSubOrders()).extracting(TradeOrderSubRespVO::getBuyerRemark).containsExactly("次日送");
        assertThat(rows.get(2).getSubOrders()).isEmpty();
    }

    @Test
    void exportUsesLocalOrderItemsAndFulfillmentWithoutMemberRpc() throws IOException {
        TradeOrderPageReqVO request = new TradeOrderPageReqVO();
        List<TradeOrderDO> orders = List.of(new TradeOrderDO().setId(8L).setNo("order-8"));
        when(orderQueryService.getOrderPage(request)).thenReturn(new PageResult<>(orders, 1L));
        when(orderQueryService.getOrderItemListByOrderId(Set.of(8L))).thenReturn(List.of(
                new TradeOrderItemDO().setOrderId(8L).setSpuName("茶叶").setSkuId(88L)));
        when(orderQueryService.getOrderSubListByOrderIds(Set.of(8L))).thenReturn(List.of());

        MockHttpServletResponse response = new MockHttpServletResponse();
        controller.exportOrderExcel(request, response);

        assertThat(response.getContentAsByteArray()).isNotEmpty();
        verify(orderQueryService).getOrderItemListByOrderId(Set.of(8L));
        verify(orderQueryService).getOrderSubListByOrderIds(Set.of(8L));
        verifyNoInteractions(memberUserApi);
    }
}
