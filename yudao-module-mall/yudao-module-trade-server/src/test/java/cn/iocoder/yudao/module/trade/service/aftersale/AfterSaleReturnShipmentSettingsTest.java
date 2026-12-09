package cn.iocoder.yudao.module.trade.service.aftersale;

import cn.iocoder.yudao.module.trade.dal.dataobject.aftersale.AfterSaleDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.aftersale.AfterSaleReturnShipmentDO;
import cn.iocoder.yudao.module.trade.dal.mysql.aftersale.AfterSaleMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.aftersale.AfterSaleReturnShipmentMapper;
import cn.iocoder.yudao.module.trade.enums.aftersale.AfterSaleStatusEnum;
import cn.iocoder.yudao.module.trade.enums.aftersale.AfterSaleWayEnum;
import cn.iocoder.yudao.module.trade.dal.dataobject.logistics.TradeMerchantLogisticsConfigDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderItemDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderSubDO;
import cn.iocoder.yudao.module.trade.dal.mysql.order.TradeOrderItemMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.order.TradeOrderSubMapper;
import cn.iocoder.yudao.module.trade.service.logistics.TradeMerchantLogisticsConfigService;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AfterSaleReturnShipmentSettingsTest {

    @Test
    void manualReturnUsesTheOrderMerchantsAddressBeforeBooking() {
        var service = new AfterSaleReturnShipmentServiceImpl();
        var shipments = mock(AfterSaleReturnShipmentMapper.class);
        var items = mock(TradeOrderItemMapper.class);
        var subs = mock(TradeOrderSubMapper.class);
        var configs = mock(TradeMerchantLogisticsConfigService.class);
        ReflectionTestUtils.setField(service, "shipmentMapper", shipments);
        ReflectionTestUtils.setField(service, "orderItemMapper", items);
        ReflectionTestUtils.setField(service, "orderSubMapper", subs);
        ReflectionTestUtils.setField(service, "merchantLogisticsConfigService", configs);
        var claim = new AfterSaleDO().setId(10L).setOrderId(1L).setOrderItemId(11L)
                .setStatus(AfterSaleStatusEnum.SELLER_AGREE.getStatus()).setWay(AfterSaleWayEnum.RETURN_AND_REFUND.getWay());
        when(items.selectById(11L)).thenReturn(new TradeOrderItemDO().setOrderId(1L).setSubOrderId(12L));
        when(subs.selectById(12L)).thenReturn(new TradeOrderSubDO().setOrderId(1L).setMerchantId(30L));
        when(configs.getReturnAddressConfig(30L)).thenReturn(new TradeMerchantLogisticsConfigDO()
                .setReturnSameAsSender(false).setReturnName("仓库").setReturnPhone("12345678")
                .setReturnProvince("浙江省").setReturnCity("杭州市").setReturnDistrict("余杭区").setReturnAddress("1号"));

        assertThat(service.getReturnRecipient(claim)).extracting("name", "phone", "address")
                .containsExactly("仓库", "12345678", "浙江省 杭州市 余杭区 1号");
        when(shipments.selectByAfterSaleId(10L)).thenReturn(new AfterSaleReturnShipmentDO()
                .setWarehouseName("原收件人").setWarehouseAddress("原仓库"));
        assertThat(service.getReturnRecipient(claim).address()).isEqualTo("原仓库");
        claim.setWay(AfterSaleWayEnum.REFUND.getWay());
        assertThat(service.getReturnRecipient(claim)).isNull();
    }

    @Test
    void existingBookingPreviewUsesItsSavedWarehouse() {
        var service = new AfterSaleReturnShipmentServiceImpl();
        var afterSales = mock(AfterSaleMapper.class);
        var shipments = mock(AfterSaleReturnShipmentMapper.class);
        ReflectionTestUtils.setField(service, "afterSaleMapper", afterSales);
        ReflectionTestUtils.setField(service, "shipmentMapper", shipments);
        when(afterSales.selectByIdAndUserId(10L, 2L)).thenReturn(new AfterSaleDO().setId(10L)
                .setStatus(AfterSaleStatusEnum.SELLER_AGREE.getStatus()).setWay(AfterSaleWayEnum.RETURN_AND_REFUND.getWay()));
        var booked = new AfterSaleReturnShipmentDO().setMerchantId(30L).setAfterSaleId(10L)
                .setWarehouseAddress("原售后仓");
        when(shipments.selectByAfterSaleId(10L)).thenReturn(booked);

        assertThat(service.preview(2L, 10L)).isSameAs(booked);
    }

    @Test
    void bookingsRetainTheirSelectedWarehouseAndBillingWhenMerchantUpdatesSettings() {
        var config = new TradeMerchantLogisticsConfigDO().setServiceCode("2").setMonthlyCard("card-a")
                .setSenderName("发货人").setSenderPhone("13800000000").setSenderProvince("浙江省")
                .setSenderCity("杭州市").setSenderDistrict("余杭区").setSenderAddress("发货仓");
        var original = AfterSaleReturnShipmentServiceImpl.applyReturnSettings(new AfterSaleReturnShipmentDO(), config);
        config.setReturnSameAsSender(false).setReturnName("退货人").setReturnPhone("13900000000")
                .setReturnProvince("江苏省").setReturnCity("苏州市").setReturnDistrict("吴中区")
                .setReturnAddress("售后仓").setServiceCode("1").setMonthlyCard("card-b");
        var next = AfterSaleReturnShipmentServiceImpl.applyReturnSettings(new AfterSaleReturnShipmentDO(), config);
        assertThat(original).extracting("warehouseName", "warehousePhone", "warehouseProvince", "warehouseCity",
                "warehouseDistrict", "warehouseAddress", "serviceCode", "monthlyCard")
                .containsExactly("发货人", "13800000000", "浙江省", "杭州市", "余杭区", "发货仓", "2", "card-a");
        assertThat(next).extracting("warehouseName", "warehousePhone", "warehouseProvince", "warehouseCity",
                "warehouseDistrict", "warehouseAddress", "serviceCode", "monthlyCard")
                .containsExactly("退货人", "13900000000", "江苏省", "苏州市", "吴中区", "售后仓", "1", "card-b");
    }
}
