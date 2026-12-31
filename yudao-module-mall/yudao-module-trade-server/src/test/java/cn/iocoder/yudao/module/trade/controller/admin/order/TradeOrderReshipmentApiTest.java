package cn.iocoder.yudao.module.trade.controller.admin.order;

import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.module.member.api.user.MemberUserApi;
import cn.iocoder.yudao.module.trade.controller.admin.order.vo.TradeOrderReshipmentRespVO;
import cn.iocoder.yudao.module.trade.controller.app.order.AppTradeOrderController;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderSubDO;
import cn.iocoder.yudao.module.trade.framework.order.config.TradeOrderProperties;
import cn.iocoder.yudao.module.trade.service.delivery.DeliveryExpressService;
import cn.iocoder.yudao.module.trade.service.logistics.LogisticsWaybillService;
import cn.iocoder.yudao.module.trade.service.order.TradeOrderLogService;
import cn.iocoder.yudao.module.trade.service.order.TradeOrderQueryService;
import cn.iocoder.yudao.module.trade.service.order.TradeOrderUpdateService;
import cn.iocoder.yudao.module.trade.service.order.TradeWechatShippingService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.RequestMapping;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TradeOrderReshipmentApiTest {

    @Mock private TradeOrderQueryService query;
    @Mock private TradeOrderUpdateService update;
    @Mock private TradeOrderLogService logs;
    @Mock private TradeWechatShippingService shipping;
    @Mock private LogisticsWaybillService waybills;
    @Mock private MemberUserApi members;
    @Mock private DeliveryExpressService express;
    @Mock private TradeOrderProperties properties;
    @InjectMocks private TradeOrderController admin;
    @InjectMocks private AppTradeOrderController app;

    @Test
    void reshipmentWritesRequireOrderUpdatePermission() {
        var routes = new HashMap<String, String>();
        for (var method : TradeOrderController.class.getDeclaredMethods()) {
            var mapping = AnnotatedElementUtils.findMergedAnnotation(method, RequestMapping.class);
            if (mapping == null) {
                continue;
            }
            for (String path : mapping.path()) {
                if (path.startsWith("/reshipment/")) {
                    var permission = method.getAnnotation(PreAuthorize.class);
                    routes.put(mapping.method()[0] + " " + path, permission == null ? "" : permission.value());
                }
            }
        }
        assertThat(routes).containsOnlyKeys("POST /reshipment/create", "PUT /reshipment/update", "DELETE /reshipment/delete");
        assertThat(routes.values()).containsOnly("@ss.hasPermission('trade:order:update')");
    }

    @Test
    void bothDetailsExposeTheSameReshipmentWithoutChangingParcelNumbering() {
        var order = new TradeOrderDO().setId(1L).setUserId(7L).setDeliveryType(1).setStatus(10);
        order.setCreateTime(LocalDateTime.now());
        var parcels = List.of(new TradeOrderSubDO().setId(11L).setDeliveryType(1).setStatus(20).setLogisticsNo("OLD"),
                new TradeOrderSubDO().setId(12L).setDeliveryType(1).setStatus(10));
        var rows = List.of(new TradeOrderReshipmentRespVO(81L, 11L, 5L, "顺丰", "SF-1"));
        when(query.getAdminOrderIncludingDeleted(1L)).thenReturn(order);
        when(query.getOrder(null, 1L)).thenReturn(order);
        when(query.getOrderSubListByOrderIdIncludingDeleted(1L)).thenReturn(parcels);
        when(query.getOrderSubListByOrderId(1L)).thenReturn(parcels);
        when(members.getUser(7L)).thenReturn(CommonResult.success(null));
        when(query.getReshipments(1L)).thenReturn(rows);

        var adminDetail = admin.getOrderDetail(1L).getCheckedData();
        assertThat(adminDetail.getReshipments()).isEqualTo(rows);
        assertThat(adminDetail.getCanReship()).isFalse();
        assertThat(adminDetail.getSubOrders()).extracting(row -> row.getCanReship()).containsExactly(true, false);
        var buyerDetail = app.getOrderDetail(1L, false).getCheckedData();
        assertThat(buyerDetail.getReshipments()).isEqualTo(rows);
        assertThat(buyerDetail.getSubOrders()).extracting(row -> row.getParcelIndex()).containsExactly(1, 2);
    }

    @Test
    void trackingUsesTheReshipmentOnlyWhenRequested() {
        app.getOrderExpressTrackList(1L, 11L, 81L);
        app.getOrderExpressTrackList(1L, 11L, null);
        app.getOrderExpressTrackList(1L, null, null);
        verify(query).getReshipmentTrackList(1L, null, 11L, 81L);
        verify(query).getPackageTrackList(1L, null, 11L);
        verify(query).getExpressTrackList(1L, null);
    }
}
