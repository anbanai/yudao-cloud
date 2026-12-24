package cn.iocoder.yudao.module.trade.service.order;

import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.module.trade.controller.admin.order.vo.TradeOrderSubMerchantRemarkReqVO;
import cn.iocoder.yudao.module.trade.controller.app.order.vo.AppTradeOrderBuyerRemarkUpdateReqVO;
import cn.iocoder.yudao.module.trade.dal.dataobject.logistics.TradeLogisticsWaybillDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.logistics.TradeWechatLogisticsWaybillDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderSubDO;
import cn.iocoder.yudao.module.trade.dal.mysql.logistics.TradeLogisticsWaybillMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.logistics.TradeWechatLogisticsWaybillMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.order.TradeOrderMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.order.TradeOrderSubMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class TradeOrderSubRemarkUpdateTest {

    private final TradeOrderUpdateServiceImpl service = new TradeOrderUpdateServiceImpl();
    private final TradeOrderMapper orders = mock(TradeOrderMapper.class);
    private final TradeOrderSubMapper subOrders = mock(TradeOrderSubMapper.class);
    private final TradeLogisticsWaybillMapper sfWaybills = mock(TradeLogisticsWaybillMapper.class);
    private final TradeWechatLogisticsWaybillMapper wechatWaybills = mock(TradeWechatLogisticsWaybillMapper.class);
    private final TradeOrderSubDO merchantA = new TradeOrderSubDO().setId(11L).setOrderId(1L)
            .setMerchantId(101L).setStatus(10).setBuyerRemark("旧备注");
    private final TradeOrderSubDO merchantB = new TradeOrderSubDO().setId(12L).setOrderId(1L)
            .setMerchantId(102L).setStatus(10);

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(service, "tradeOrderMapper", orders);
        ReflectionTestUtils.setField(service, "tradeOrderSubMapper", subOrders);
        ReflectionTestUtils.setField(service, "waybillMapper", sfWaybills);
        ReflectionTestUtils.setField(service, "wechatWaybillMapper", wechatWaybills);
        when(orders.selectByIdForUpdate(1L)).thenReturn(new TradeOrderDO().setId(1L).setUserId(2L).setStatus(10));
        when(subOrders.selectListByOrderIdForUpdate(1L)).thenReturn(List.of(merchantA, merchantB));
    }

    @Test
    void buyerEditsAllParcelsOfOneMerchantAndAdminOnlyEditsTheChosenParcel() {
        var second = new TradeOrderSubDO().setId(13L).setOrderId(1L).setMerchantId(101L).setStatus(10);
        when(subOrders.selectListByOrderIdForUpdate(1L)).thenReturn(List.of(merchantA, merchantB, second));
        var buyer = new AppTradeOrderBuyerRemarkUpdateReqVO().setId(1L).setMerchantId(101L);
        service.updateBuyerRemark(2L, buyer.setBuyerRemark(" 周五送达 "));
        service.updateBuyerRemark(2L, buyer.setBuyerRemark(""));
        verify(subOrders).updateBuyerRemark(List.of(11L, 13L), "周五送达");
        verify(subOrders).updateBuyerRemark(List.of(11L, 13L), null);

        var admin = new TradeOrderSubMerchantRemarkReqVO().setId(1L).setSubOrderId(13L);
        service.updateSubOrderMerchantRemark(admin.setMerchantRemark(" 包装 "));
        service.updateSubOrderMerchantRemark(admin.setMerchantRemark("  "));
        verify(subOrders).updateMerchantRemark(13L, "包装");
        verify(subOrders).updateMerchantRemark(13L, null);
        verify(subOrders, never()).updateMerchantRemark(eq(11L), any());
        verify(orders, never()).updateById(any(TradeOrderDO.class));
    }

    @Test
    void rejectsAnotherBuyersOrderAndUnknownMerchantOrParcel() {
        var buyer = new AppTradeOrderBuyerRemarkUpdateReqVO().setId(1L).setMerchantId(101L).setBuyerRemark("轻放");
        assertThrows(ServiceException.class, () -> service.updateBuyerRemark(7L, buyer));
        assertThrows(ServiceException.class, () -> service.updateBuyerRemark(2L, buyer.setMerchantId(501L)));
        assertThrows(ServiceException.class, () -> service.updateSubOrderMerchantRemark(
                new TradeOrderSubMerchantRemarkReqVO().setId(1L).setSubOrderId(99L).setMerchantRemark("打包")));
        verify(subOrders, never()).updateBuyerRemark(any(), any());
        verify(subOrders, never()).updateMerchantRemark(any(), any());
    }

    @Test
    void anyWaybillPermanentlyLocksItsParcelAndBuyerNotesForTheSameMerchantOnly() {
        var second = new TradeOrderSubDO().setId(13L).setOrderId(1L).setMerchantId(101L).setStatus(10);
        var parcels = List.of(merchantA, merchantB, second);
        when(subOrders.selectListByOrderIdForUpdate(1L)).thenReturn(parcels);
        var order = new TradeOrderDO().setId(1L).setStatus(10);
        var sf = new TradeLogisticsWaybillDO().setOrderId(1L).setSubOrderId(11L);
        when(sfWaybills.selectRemarkLocks(any())).thenReturn(List.of(sf));
        for (String status : List.of("CREATING", "FAILED", "CANCELLED", "CREATED")) {
            sf.setStatus(status);
            assertThat(service.getEditableBuyerRemarkMerchantIds(order, parcels)).containsExactly(102L);
            assertThat(service.getEditableMerchantRemarkSubOrderIds(List.of(order), parcels))
                    .containsExactlyInAnyOrder(12L, 13L);
            assertThrows(ServiceException.class, () -> service.updateBuyerRemark(2L,
                    new AppTradeOrderBuyerRemarkUpdateReqVO().setId(1L).setMerchantId(101L).setBuyerRemark("快")));
            assertThrows(ServiceException.class, () -> service.updateSubOrderMerchantRemark(
                    new TradeOrderSubMerchantRemarkReqVO().setId(1L).setSubOrderId(11L).setMerchantRemark("快")));
        }
        service.updateBuyerRemark(2L,
                new AppTradeOrderBuyerRemarkUpdateReqVO().setId(1L).setMerchantId(102L).setBuyerRemark("快"));
        verify(subOrders).updateBuyerRemark(List.of(12L), "快");
    }

    @Test
    void shippedCancelledAndHistoricalWholeOrderWaybillsDisableEditing() {
        var parcels = List.of(merchantA, merchantB);
        var order = new TradeOrderDO().setId(1L).setStatus(0);
        assertThat(service.getEditableBuyerRemarkMerchantIds(order, parcels)).containsExactlyInAnyOrder(101L, 102L);
        merchantA.setStatus(20);
        merchantB.setStatus(40);
        assertThat(service.getEditableBuyerRemarkMerchantIds(order, parcels)).isEmpty();
        merchantB.setStatus(10);
        when(wechatWaybills.selectRemarkLocks(any())).thenReturn(List.of(
                new TradeWechatLogisticsWaybillDO().setOrderId(1L).setStatus("FAILED")));
        assertThat(service.getEditableBuyerRemarkMerchantIds(order, parcels)).isEmpty();
        assertThrows(ServiceException.class, () -> service.updateBuyerRemark(2L,
                new AppTradeOrderBuyerRemarkUpdateReqVO().setId(1L).setMerchantId(102L).setBuyerRemark("轻放")));
    }

    @Test
    void rejectsShippedParcelsOnBothWritePaths() {
        merchantA.setStatus(20);
        var buyer = new AppTradeOrderBuyerRemarkUpdateReqVO().setId(1L).setMerchantId(101L).setBuyerRemark("周五送");
        var admin = new TradeOrderSubMerchantRemarkReqVO().setId(1L).setSubOrderId(11L).setMerchantRemark("代发");
        assertThrows(ServiceException.class, () -> service.updateBuyerRemark(2L, buyer));
        assertThrows(ServiceException.class, () -> service.updateSubOrderMerchantRemark(admin));
        verify(subOrders, never()).updateBuyerRemark(any(), any());
        verify(subOrders, never()).updateMerchantRemark(any(), any());
    }

    @Test
    void rejectsOversizedOrMissingValuesButAllowsExplicitClearing() {
        try (var factory = jakarta.validation.Validation.buildDefaultValidatorFactory()) {
            var validator = factory.getValidator();
            var buyer = new AppTradeOrderBuyerRemarkUpdateReqVO().setId(1L).setMerchantId(101L);
            var admin = new TradeOrderSubMerchantRemarkReqVO().setId(1L).setSubOrderId(11L);
            assertThat(validator.validate(buyer)).isNotEmpty();
            assertThat(validator.validate(admin)).isNotEmpty();
            assertThat(validator.validate(buyer.setBuyerRemark("甲".repeat(201)))).isNotEmpty();
            assertThat(validator.validate(admin.setMerchantRemark("乙".repeat(200)))).isEmpty();
            assertThat(validator.validate(admin.setMerchantRemark("乙".repeat(201)))).isNotEmpty();
            assertThat(validator.validate(buyer.setBuyerRemark(""))).isEmpty();
            assertThat(validator.validate(admin.setMerchantRemark(""))).isEmpty();
        }
    }
}
