package cn.iocoder.yudao.module.trade.service.aftersale;

import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.module.member.api.address.MemberAddressApi;
import cn.iocoder.yudao.module.member.api.address.dto.MemberAddressRespDTO;
import cn.iocoder.yudao.module.trade.controller.admin.aftersale.vo.AfterSaleOrderShipmentRespVO;
import cn.iocoder.yudao.module.trade.controller.app.aftersale.vo.AppAfterSaleReturnRecipientReqVO;
import cn.iocoder.yudao.module.trade.controller.app.aftersale.vo.AppReturnShipmentCreateReqVO;
import cn.iocoder.yudao.module.trade.dal.dataobject.aftersale.AfterSaleDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.aftersale.AfterSaleReturnShipmentDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.aftersale.AfterSaleReturnTraceDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.logistics.TradeLogisticsAccountDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.logistics.TradeMerchantLogisticsConfigDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderItemDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderSubDO;
import cn.iocoder.yudao.module.trade.dal.mysql.aftersale.AfterSaleMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.aftersale.AfterSaleReturnShipmentMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.aftersale.AfterSaleReturnTraceMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.logistics.TradeLogisticsAccountMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.order.TradeOrderItemMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.order.TradeOrderSubMapper;
import cn.iocoder.yudao.module.trade.enums.aftersale.ReturnShipmentFeePayerEnum;
import cn.iocoder.yudao.module.trade.framework.logistics.returnshipment.ReturnShipmentProvider;
import cn.iocoder.yudao.module.trade.service.logistics.TradeMerchantLogisticsConfigService;
import cn.iocoder.yudao.module.trade.service.order.TradeOrderQueryService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AfterSaleReturnRecipientTest {

    @InjectMocks private AfterSaleReturnShipmentServiceImpl service;
    @Mock private AfterSaleMapper claims;
    @Mock private AfterSaleReturnShipmentMapper shipments;
    @Mock private AfterSaleReturnTraceMapper traces;
    @Mock private TradeLogisticsAccountMapper accounts;
    @Mock private TradeOrderItemMapper items;
    @Mock private TradeOrderSubMapper subs;
    @Mock private TradeMerchantLogisticsConfigService configs;
    @Mock private MemberAddressApi addresses;
    @Mock private ReturnShipmentProvider provider;
    @Mock private ReturnShipmentFeePolicy feePolicy;
    @Mock private PlatformTransactionManager transactions;
    @Mock private TradeOrderQueryService orders;

    private final AfterSaleDO claim = new AfterSaleDO().setId(10L).setUserId(2L).setOrderId(1L)
            .setOrderItemId(11L).setStatus(20).setWay(20);
    private final AppAfterSaleReturnRecipientReqVO recipient = new AppAfterSaleReturnRecipientReqVO()
            .setName(" 临时收件人 ").setPhone("028-12345678").setProvinceName("四川省")
            .setCityName("成都市").setDistrictName("双流区").setDetailAddress(" 本次退货仓 ");

    @Test
    void savesOnlyOnTheOwnedClaimAndReturnsTheNormalizedAddress() {
        when(claims.selectByIdForUpdate(10L)).thenReturn(claim);
        var response = service.updateReturnRecipient(2L, 10L, recipient);
        assertThat(response.address()).isEqualTo("四川省 成都市 双流区 本次退货仓");
        assertThat(response.name()).isEqualTo("临时收件人");
        verify(claims).updateById(argThat((AfterSaleDO update) -> update.getId() == 10L
                && "本次退货仓".equals(update.getReturnRecipientOverride().getDetailAddress())
                && update.getStatus() == null && update.getRefundPrice() == null));
        verifyNoInteractions(configs, items, subs, provider);
    }

    @Test
    void rejectsAnotherUsersClaimAndClaimsOutsideTheReturnStage() {
        when(claims.selectByIdForUpdate(10L)).thenReturn(claim);
        assertThatThrownBy(() -> service.updateReturnRecipient(3L, 10L, recipient)).isInstanceOf(ServiceException.class);
        claim.setStatus(30);
        assertThatThrownBy(() -> service.updateReturnRecipient(2L, 10L, recipient)).isInstanceOf(ServiceException.class);
        claim.setStatus(20).setWay(10);
        assertThatThrownBy(() -> service.updateReturnRecipient(2L, 10L, recipient)).isInstanceOf(ServiceException.class);
        verify(claims, never()).updateById(any(AfterSaleDO.class));
    }

    @Test
    void activeOrUnresolvedPickupMustBeCancelledBeforeEditing() {
        when(claims.selectByIdForUpdate(10L)).thenReturn(claim);
        for (String status : new String[]{"CREATING", "UNKNOWN", "PICKUP_PENDING", "CANCEL_REQUESTED", "PICKED_UP"}) {
            when(shipments.selectByAfterSaleId(10L)).thenReturn(new AfterSaleReturnShipmentDO().setStatus(status));
            assertThatThrownBy(() -> service.updateReturnRecipient(2L, 10L, recipient)).isInstanceOf(ServiceException.class);
        }
        verify(claims, never()).updateById(any(AfterSaleDO.class));
    }

    @Test
    void cancelledPickupCanUseANewRecipient() {
        when(claims.selectByIdForUpdate(10L)).thenReturn(claim);
        when(shipments.selectByAfterSaleId(10L)).thenReturn(new AfterSaleReturnShipmentDO()
                .setStatus("CANCELLED").setWarehouseAddress("旧地址"));
        assertThat(service.updateReturnRecipient(2L, 10L, recipient).detailAddress()).isEqualTo("本次退货仓");
    }

    @ParameterizedTest
    @ValueSource(ints = {20, 30})
    void retryUsesTheEditedRecipientAndPreservesMerchantBilling(int way) {
        claim.setWay(way).setReturnRecipientOverride(new AfterSaleDO.ReturnAddress().setName("新收件人")
                .setPhone("13800000000").setProvinceName("四川省").setCityName("成都市")
                .setDistrictName("双流区").setDetailAddress("修改后的仓库"));
        when(provider.isAvailable()).thenReturn(true);
        when(claims.selectById(10L)).thenReturn(claim);
        when(claims.selectByIdForUpdate(10L)).thenReturn(claim);
        var failed = new AfterSaleReturnShipmentDO().setId(5L).setStatus("CREATE_FAILED").setWarehouseAddress("旧仓库")
                .setProviderOrderNo("RET-1").setErrorCode("20036").setServiceCode("2")
                .setFeePayer("MERCHANT").setMonthlyCard("merchant-card");
        when(shipments.selectByAfterSaleId(10L)).thenReturn(failed);
        when(shipments.selectByIdForUpdate(5L)).thenReturn(failed);
        when(transactions.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        when(provider.create(any())).thenReturn(new ReturnShipmentProvider.Result("RET-2", "SF002", "PICKUP_PENDING", "{}"));
        when(shipments.update(any(AfterSaleReturnShipmentDO.class), any())).thenReturn(1);

        var retried = service.retry(10L);
        assertThat(retried.getWarehouseAddress()).isEqualTo("修改后的仓库");
        assertThat(retried.getErrorCode()).isNull();
        assertThat(retried.getWaybillNo()).isEqualTo("SF002");
        assertThat(retried).extracting("serviceCode", "feePayer", "monthlyCard")
                .containsExactly("2", "MERCHANT", "merchant-card");
    }

    @Test
    void validatesRecipientFieldsAndAcceptsLandlines() {
        try (var factory = jakarta.validation.Validation.buildDefaultValidatorFactory()) {
            var validator = factory.getValidator();
            assertThat(validator.validate(recipient)).isEmpty();
            recipient.setPhone("123").setDetailAddress(" ");
            assertThat(validator.validate(recipient)).extracting(item -> item.getPropertyPath().toString())
                    .containsExactlyInAnyOrder("phone", "detailAddress");
        }
    }

    @Test
    void cancelledPickupRestoresConfiguredReturnWarehouse() {
        when(shipments.selectByAfterSaleId(10L)).thenReturn(new AfterSaleReturnShipmentDO()
                .setStatus("CANCELLED").setWarehouseAddress("临时收件地址"));
        when(items.selectById(11L)).thenReturn(new TradeOrderItemDO().setOrderId(1L).setSubOrderId(12L));
        when(subs.selectById(12L)).thenReturn(new TradeOrderSubDO().setOrderId(1L).setMerchantId(30L)
                .setReceiveTime(LocalDateTime.now()).setSenderName("发货人").setSenderPhone("13800000000").setSenderProvince("四川省")
                .setSenderCity("成都市").setSenderDistrict("双流区").setSenderAddress("原发货地址"));
        when(configs.getReturnAddressConfig(30L)).thenReturn(new TradeMerchantLogisticsConfigDO()
                .setReturnSameAsSender(false).setReturnAddress("默认退货仓"));
        assertThat(service.getReturnRecipient(claim).detailAddress()).isEqualTo("默认退货仓");
    }

    @Test
    void rejectsInvalidPickupSlotsAndOversizedReturnNotes() {
        var tomorrow = LocalDateTime.now().plusDays(1).toLocalDate();
        for (int hour = 0; hour < 24; hour++) {
            assertThat(AfterSaleReturnShipmentServiceImpl.validAppointment(tomorrow.atTime(hour, 0)))
                    .as("pickup at %02d:00", hour).isEqualTo(List.of(9, 11, 13, 15, 17).contains(hour));
        }
        assertThat(AfterSaleReturnShipmentServiceImpl.validAppointment(tomorrow.atTime(11, 1))).isFalse();
        assertThat(AfterSaleReturnShipmentServiceImpl.validAppointment(tomorrow.minusDays(2).atTime(11, 0))).isFalse();
        try (var factory = jakarta.validation.Validation.buildDefaultValidatorFactory()) {
            var request = new AppReturnShipmentCreateReqVO().setReturnDescription("a".repeat(201))
                    .setReturnMediaUrls(List.of("1", "2", "3", "4", "5")).setReturnRecipient(recipient.setPhone("123"));
            assertThat(factory.getValidator().validate(request)).extracting(v -> v.getPropertyPath().toString())
                    .contains("returnDescription", "returnMediaUrls", "returnRecipient.phone");
        }
    }

    @Test
    void pickupDraftIsSentOnlyToCarrierAndSupplementIsSaved() {
        var request = prepareBooking().setReturnRecipient(recipient.setDetailAddress("新地址"))
                .setReturnDescription("请检查包装").setReturnMediaUrls(List.of("https://example.org/1.jpg"));
        assertThat(service.create(2L, 10L, request).getWarehouseAddress()).isEqualTo("新地址");
        verify(claims).updateById(argThat((AfterSaleDO update) -> update.getId() == 10L
                && update.getReturnRecipientOverride() == null && "请检查包装".equals(update.getReturnDescription())
                && request.getReturnMediaUrls().equals(update.getReturnMediaUrls())));
    }

    private TradeMerchantLogisticsConfigDO config;

    @Test
    void rebookingCreatesANewShipmentAndPreservesTheCancelledOne() {
        var request = prepareBooking();
        var previous = new AfterSaleReturnShipmentDO().setId(5L).setAfterSaleId(10L)
                .setStatus("CANCELLED").setIdempotencyKey("old-request").setWaybillNo("SF000");
        when(shipments.selectByAfterSaleId(10L)).thenReturn(previous);
        when(shipments.selectLatestByAfterSaleIdForUpdate(10L)).thenReturn(previous);

        assertThat(service.create(2L, 10L, request).getWaybillNo()).isEqualTo("SF001");
        verify(shipments).insert(argThat((AfterSaleReturnShipmentDO row) -> row.getAfterSaleId().equals(10L)));
        assertThat(previous.getStatus()).isEqualTo("CANCELLED");
        assertThat(previous.getWaybillNo()).isEqualTo("SF000");
    }

    @Test
    void replayOfACancelledRequestDoesNotResubmitToTheCarrier() {
        var previous = new AfterSaleReturnShipmentDO().setId(5L).setStatus("CANCELLED");
        when(claims.selectByIdAndUserId(10L, 2L)).thenReturn(claim);
        when(provider.isAvailable()).thenReturn(true);
        when(shipments.selectByAfterSaleIdAndIdempotencyKey(10L, "old-request")).thenReturn(previous);

        assertThat(service.create(2L, 10L, new AppReturnShipmentCreateReqVO().setRequestNo("old-request")))
                .isSameAs(previous);
        verify(provider, never()).create(any());
    }

    @Test
    void readsOnlyTheSelectedCancelledShipmentTracesForTheOwner() {
        when(claims.selectByIdAndUserId(10L, 2L)).thenReturn(claim);
        when(shipments.selectById(5L)).thenReturn(new AfterSaleReturnShipmentDO().setAfterSaleId(10L).setStatus("CANCELLED"));
        when(shipments.selectById(6L)).thenReturn(new AfterSaleReturnShipmentDO().setAfterSaleId(20L).setStatus("CANCELLED"));
        when(traces.selectListByShipmentId(5L)).thenReturn(List.of(new AfterSaleReturnTraceDO().setDescription("第一笔预约")));

        assertThat(service.getCancelledShipmentTraces(2L, 10L, 5L)).extracting(AfterSaleReturnTraceDO::getDescription)
                .containsExactly("第一笔预约");
        assertThatThrownBy(() -> service.getCancelledShipmentTraces(2L, 10L, 6L)).isInstanceOf(ServiceException.class);
        assertThatThrownBy(() -> service.getCancelledShipmentTraces(3L, 10L, 5L)).isInstanceOf(ServiceException.class);
        verifyNoMoreInteractions(traces);
    }

    @Test
    void pickupRequiresOriginalParcelReceipt() {
        when(claims.selectByIdAndUserId(10L, 2L)).thenReturn(claim);
        when(items.selectById(11L)).thenReturn(new TradeOrderItemDO().setOrderId(1L).setSubOrderId(12L));
        when(subs.selectById(12L)).thenReturn(new TradeOrderSubDO().setOrderId(1L).setMerchantId(30L));

        assertThatThrownBy(() -> service.preview(2L, 10L)).hasMessageContaining("签收后才可预约");
        verifyNoInteractions(accounts, provider);
    }

    @Test
    void originalReturnBlocksBookingEvenWhenTheOrderWasAutoConfirmed() {
        var order = new TradeOrderDO().setId(1L);
        var item = new TradeOrderItemDO().setOrderId(1L).setSubOrderId(12L);
        when(claims.selectByIdAndUserId(10L, 2L)).thenReturn(claim);
        when(items.selectById(11L)).thenReturn(item);
        when(subs.selectById(12L)).thenReturn(new TradeOrderSubDO().setOrderId(1L).setMerchantId(30L)
                .setReceiveTime(LocalDateTime.now()));
        when(orders.getOrder(1L)).thenReturn(order);
        when(orders.getAfterSaleOrderShipment(order, item, true)).thenReturn(new AfterSaleOrderShipmentRespVO()
                .setTrackStatus(AfterSaleOrderShipmentRespVO.TRACK_RETURN_TO_SENDER));

        assertThatThrownBy(() -> service.preview(2L, 10L)).hasMessageContaining("无需另约取件");
        verifyNoInteractions(accounts, provider);
    }

    private AppReturnShipmentCreateReqVO prepareBooking() {
        when(claims.selectByIdAndUserId(10L, 2L)).thenReturn(claim);
        var lockedClaim = new AfterSaleDO().setId(10L).setUserId(2L).setStatus(20).setWay(20)
                .setReturnRecipientOverride(new AfterSaleDO.ReturnAddress().setName("临时收件人").setPhone("028-12345678")
                        .setProvinceName("四川省").setCityName("成都市").setDistrictName("双流区").setDetailAddress("本次退货仓"));
        when(claims.selectByIdForUpdate(10L)).thenReturn(lockedClaim);
        when(provider.isAvailable()).thenReturn(true);
        when(addresses.getAddress(3L, 2L)).thenReturn(CommonResult.success(new MemberAddressRespDTO()
                .setId(3L).setUserId(2L).setName("买家").setMobile("13800000000").setAreaId(510116).setDetailAddress("买家地址")));
        when(accounts.selectDefaultEnabled()).thenReturn(new TradeLogisticsAccountDO().setId(4L));
        when(items.selectById(11L)).thenReturn(new TradeOrderItemDO().setOrderId(1L).setSubOrderId(12L));
        when(subs.selectById(12L)).thenReturn(new TradeOrderSubDO().setOrderId(1L).setMerchantId(30L)
                .setReceiveTime(LocalDateTime.now()).setSenderName("发货人").setSenderPhone("13800000000").setSenderProvince("四川省")
                .setSenderCity("成都市").setSenderDistrict("双流区").setSenderAddress("原发货地址"));
        config = new TradeMerchantLogisticsConfigDO().setReturnSameAsSender(false)
                .setReturnName("默认收件人").setReturnPhone("13900000000").setReturnAddress("默认退货仓")
                .setMonthlyCard("merchant-card").setServiceCode("2");
        when(configs.getRequiredReturnConfig(30L)).thenReturn(config);
        when(feePolicy.resolve(claim)).thenReturn(ReturnShipmentFeePayerEnum.MERCHANT);
        when(transactions.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        when(provider.create(any())).thenReturn(new ReturnShipmentProvider.Result("RET-1", "SF001", "PICKUP_PENDING", "{}"));
        when(shipments.update(any(AfterSaleReturnShipmentDO.class), any())).thenReturn(1);

        return new AppReturnShipmentCreateReqVO().setAddressId(3L).setPackageWeight(BigDecimal.ONE)
                .setAppointmentTime(LocalDateTime.now().plusDays(1).toLocalDate().atTime(11, 0)).setRequestNo("request-1");
    }

    @Test
    void carrierReceivesTheConfiguredReturnAddressWhenTheOrderSenderDiffers() {
        var request = prepareBooking();
        when(claims.selectByIdForUpdate(10L)).thenReturn(claim);

        assertThat(service.create(2L, 10L, request).getWarehouseAddress()).isEqualTo("默认退货仓");
        verify(provider).create(argThat(shipment -> "默认退货仓".equals(shipment.getWarehouseAddress())
                && "默认收件人".equals(shipment.getWarehouseName()) && "13900000000".equals(shipment.getWarehousePhone())));
    }

    @Test
    void carrierReceivesTheLatestClaimAddressWithoutChangingMerchantBilling() {
        var result = service.create(2L, 10L, prepareBooking());
        assertThat(result.getWarehouseAddress()).isEqualTo("本次退货仓");
        verify(provider).create(argThat(shipment -> "本次退货仓".equals(shipment.getWarehouseAddress())
                && "临时收件人".equals(shipment.getWarehouseName()) && "028-12345678".equals(shipment.getWarehousePhone())
                && "merchant-card".equals(shipment.getMonthlyCard()) && shipment.getMerchantId() == 30L));
        assertThat(config.getReturnAddress()).isEqualTo("默认退货仓");
    }
}
