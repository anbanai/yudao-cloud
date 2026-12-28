package cn.iocoder.yudao.module.trade.service.aftersale;

import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.common.util.json.JsonUtils;
import cn.iocoder.yudao.framework.security.core.service.SecurityFrameworkService;
import cn.iocoder.yudao.framework.test.core.ut.BaseDbUnitTest;
import cn.iocoder.yudao.module.member.api.level.MemberLevelApi;
import cn.iocoder.yudao.module.member.api.user.MemberUserApi;
import cn.iocoder.yudao.module.member.api.point.MemberPointApi;
import cn.iocoder.yudao.module.member.enums.MemberExperienceBizTypeEnum;
import cn.iocoder.yudao.module.member.enums.point.MemberPointBizTypeEnum;
import cn.iocoder.yudao.module.pay.api.refund.PayRefundApi;
import cn.iocoder.yudao.module.pay.api.refund.dto.PayRefundRespDTO;
import cn.iocoder.yudao.module.pay.enums.refund.PayRefundStatusEnum;
import cn.iocoder.yudao.module.trade.controller.admin.aftersale.vo.AfterSaleDisagreeReqVO;
import cn.iocoder.yudao.module.trade.controller.admin.aftersale.AfterSaleController;
import cn.iocoder.yudao.module.pay.api.notify.dto.PayRefundNotifyReqDTO;
import cn.iocoder.yudao.module.trade.controller.admin.order.vo.TradeOrderPageReqVO;
import cn.iocoder.yudao.module.trade.controller.admin.order.vo.TradeOrderDeliveryReqVO;
import cn.iocoder.yudao.module.trade.service.message.TradeMessageService;
import cn.iocoder.yudao.module.trade.service.config.TradeConfigService;
import cn.iocoder.yudao.module.trade.controller.app.aftersale.vo.AppAfterSaleCreateReqVO;
import cn.iocoder.yudao.module.trade.controller.app.order.vo.AppTradeOrderPageReqVO;
import cn.iocoder.yudao.module.trade.dal.dataobject.aftersale.AfterSaleDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.config.TradeConfigDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.logistics.TradeLogisticsAccountDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderItemDO;
import cn.iocoder.yudao.module.trade.dal.mysql.aftersale.AfterSaleMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.aftersale.AfterSaleReturnShipmentMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.aftersale.AfterSaleReturnTraceMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.logistics.TradeLogisticsAccountMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.order.TradeOrderItemMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.order.TradeOrderMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.order.TradeOrderSubMapper;
import cn.iocoder.yudao.module.trade.dal.redis.no.TradeNoRedisDAO;
import cn.iocoder.yudao.module.trade.framework.aftersale.core.aop.AfterSaleLogAspect;
import cn.iocoder.yudao.module.trade.enums.aftersale.AfterSaleStatusEnum;
import cn.iocoder.yudao.module.trade.framework.logistics.returnshipment.SfReturnShipmentProvider;
import cn.iocoder.yudao.module.trade.framework.logistics.returnshipment.ReturnShipmentProvider;
import cn.iocoder.yudao.module.trade.framework.logistics.sf.SfApiException;
import cn.iocoder.yudao.module.trade.framework.logistics.sf.SfOpenApiClient;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import cn.iocoder.yudao.module.trade.framework.order.config.TradeOrderProperties;
import cn.iocoder.yudao.module.trade.framework.order.core.aop.TradeOrderLogAspect;
import cn.iocoder.yudao.module.trade.service.order.TradeOrderQueryServiceImpl;
import cn.iocoder.yudao.module.trade.service.order.TradeOrderUpdateServiceImpl;
import cn.iocoder.yudao.module.trade.service.order.TradeWechatShippingService;
import cn.iocoder.yudao.module.trade.service.order.handler.TradeMemberPointOrderHandler;
import jakarta.annotation.Resource;
import jakarta.validation.Validation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;

import javax.sql.DataSource;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.util.ReflectionTestUtils.setField;

class AfterSaleOrderStatusTest extends BaseDbUnitTest {

    @Resource private TradeOrderMapper orders;
    @Resource private TradeOrderItemMapper items;
    @Resource private TradeOrderSubMapper subOrders;
    @Resource private AfterSaleMapper claims;
    @Resource private AfterSaleReturnShipmentMapper shipments;
    @Resource private AfterSaleReturnTraceMapper traces;
    @Resource private DataSource dataSource;
    @MockitoBean private TradeOrderUpdateServiceImpl updateProxy;

    private final TradeOrderQueryServiceImpl query = new TradeOrderQueryServiceImpl();
    private final TradeOrderUpdateServiceImpl update = new TradeOrderUpdateServiceImpl();
    private final AfterSaleServiceImpl afterSale = new AfterSaleServiceImpl();
    private final TradeConfigService configService = mock(TradeConfigService.class);
    private final AfterSaleLogService afterSaleLogs = mock(AfterSaleLogService.class);
    private final PayRefundApi pay = mock(PayRefundApi.class);
    private final SfOpenApiClient sf = mock(SfOpenApiClient.class);
    private final AfterSaleReturnShipmentServiceImpl shipmentService = new AfterSaleReturnShipmentServiceImpl();
    private JdbcTemplate jdbc;

    @BeforeEach
    void setUp() {
        jdbc = new JdbcTemplate(dataSource);
        setField(query, "tradeOrderMapper", orders);
        setField(query, "tradeOrderItemMapper", items);
        setField(query, "tradeOrderSubMapper", subOrders);
        setField(update, "tradeOrderMapper", orders);
        setField(update, "tradeOrderItemMapper", items);
        setField(update, "tradeOrderSubMapper", subOrders);
        setField(update, "tradeOrderHandlers", List.of());
        setField(update, "tradeWechatShippingService", mock(TradeWechatShippingService.class));
        setField(afterSale, "tradeOrderQueryService", query);
        setField(afterSale, "tradeOrderUpdateService", update);
        setField(afterSale, "tradeAfterSaleMapper", claims);
        setField(afterSale, "tradeConfigService", configService);
        setField(afterSale, "afterSaleLogService", afterSaleLogs);
        setField(afterSale, "transactionManager", new DataSourceTransactionManager(dataSource));
        setField(afterSale, "payRefundApi", pay);
        setField(afterSale, "returnShipmentService", mock(AfterSaleReturnShipmentService.class));
        setField(afterSale, "tradeOrderProperties", new TradeOrderProperties());
        TradeNoRedisDAO numbers = mock(TradeNoRedisDAO.class);
        when(numbers.generate(any())).thenReturn("R1", "R2", "R3");
        setField(afterSale, "tradeNoRedisDAO", numbers);
        jdbc.update("""
                INSERT INTO trade_order (id, no, type, terminal, user_id, user_ip, status, product_count, pay_status,
                    discount_price, delivery_price, adjust_price, pay_price, delivery_type, receiver_name,
                    receiver_mobile, receiver_area_id, receiver_detail_address, coupon_id, coupon_price, point_price,
                    refund_status)
                VALUES (1, 'T1', 0, 1, 1, '127.0.0.1', 10, 1, TRUE, 0, 0, 0, 100, 1, 'u', '1', 1, 'a', 0, 0, 0, 0)
                """);
        insertItem(11, null);
    }

    @AfterEach
    void clearLogs() {
        ReflectionTestUtils.invokeMethod(AfterSaleLogAspect.class, "clear");
        ReflectionTestUtils.invokeMethod(TradeOrderLogAspect.class, "clear");
    }

    @Test
    void orderItemsLoadFulfillmentStatusBeforeBuyerRemarkMigration() {
        // 旧库同样要能区分已发货、已删除子单和未拆单的商品。
        jdbc.update("""
                INSERT INTO trade_order_sub (id, order_id, no, user_id, merchant_id, status, product_count, deleted)
                VALUES (91, 1, 'S1', 1, 1, 20, 1, FALSE), (92, 1, 'S2', 1, 2, 10, 1, TRUE)
                """);
        insertItem(12, 91L);
        insertItem(13, 92L);
        jdbc.execute("ALTER TABLE trade_order_sub RENAME COLUMN buyer_remark TO hidden_remark");
        try {
            assertThat(query.getOrderItemListByOrderId(List.of(1L)))
                    .extracting(TradeOrderItemDO::getId, TradeOrderItemDO::getSubOrderStatus)
                    .containsExactlyInAnyOrder(tuple(11L, null), tuple(12L, 20), tuple(13L, null));
            assertThat(query.getOrderSubListByOrderIds(List.of(1L)))
                    .singleElement().satisfies(sub -> {
                        assertThat(sub.getId()).isEqualTo(91L);
                        assertThat(sub.getBuyerRemark()).isNull();
                    });
            assertThat(query.getOrderItem(1L, 12L).getSubOrderStatus()).isEqualTo(20);
        } finally {
            jdbc.execute("ALTER TABLE trade_order_sub RENAME COLUMN hidden_remark TO buyer_remark");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"PICKUP_PENDING", "CREATING", "UNKNOWN"})
    void cancelAfterSale_cancelsPickupWithOriginalSfOrderBeforeClosing(String status) {
        Long id = returnClaim(status);
        when(sf.invoke(any(), eq("EXP_RECE_UPDATE_ORDER"), any())).thenAnswer(invocation -> {
            assertThat(claims.selectById(id).getStatus()).isEqualTo(AfterSaleStatusEnum.SELLER_AGREE.getStatus());
            return JsonNodeFactory.instance.objectNode().put("orderId", "YD-RET-1").put("resStatus", 2);
        });

        afterSale.cancelAfterSale(1L, id);

        verify(sf).invoke(any(), eq("EXP_RECE_UPDATE_ORDER"), argThat(body ->
                body.path("orderId").asText().equals("YD-RET-1") && body.path("dealType").asInt() == 2));
        assertThat(shipments.selectByAfterSaleId(id).getStatus()).isEqualTo("CANCELLED");
        assertThat(shipments.selectByAfterSaleId(id).getCancelledTime()).isNotNull();
        assertThat(claims.selectById(id).getStatus()).isEqualTo(AfterSaleStatusEnum.BUYER_CANCEL.getStatus());
        assertThat(items.selectById(11L).getAfterSaleId()).isNull();
    }

    @Test
    void cancelAfterSale_rejectsAnotherBuyerBeforeContactingSf() {
        Long id = returnClaim("PICKUP_PENDING");
        assertThatThrownBy(() -> afterSale.cancelAfterSale(2L, id)).isInstanceOf(ServiceException.class);
        assertThat(shipments.selectByAfterSaleId(id).getStatus()).isEqualTo("PICKUP_PENDING");
        verifyNoInteractions(sf);
    }

    @ParameterizedTest
    @ValueSource(strings = {"empty", "mismatch", "rejected"})
    void cancelAfterSale_unconfirmedCarrierResponseDoesNotCloseClaim(String scenario) {
        Long id = returnClaim("PICKUP_PENDING");
        var response = JsonNodeFactory.instance.objectNode();
        if (!"empty".equals(scenario)) {
            response.put("orderId", "mismatch".equals(scenario) ? "OTHER" : "YD-RET-1")
                    .put("resStatus", "rejected".equals(scenario) ? 1 : 2);
        }
        when(sf.invoke(any(), any(), any())).thenReturn(response);
        assertThatThrownBy(() -> afterSale.cancelAfterSale(1L, id)).isInstanceOf(ServiceException.class);
        assertThat(items.selectById(11L).getAfterSaleId()).isEqualTo(id);
        assertThat(shipments.selectByAfterSaleId(id).getStatus()).isEqualTo("UNKNOWN");
    }

    @Test
    void cancelAfterSale_lateCreateResponseDoesNotReopenCancelledPickup() {
        Long id = returnClaim("CREATE_FAILED");
        var provider = mock(ReturnShipmentProvider.class);
        when(provider.isAvailable()).thenReturn(true);
        when(provider.create(any())).thenAnswer(invocation -> {
            String orderNo = shipments.selectByAfterSaleId(id).getProviderOrderNo();
            afterSale.cancelAfterSale(1L, id);
            return new ReturnShipmentProvider.Result(orderNo, "SF001", "PICKUP_PENDING", "{}");
        });
        setField(shipmentService, "returnShipmentProvider", provider);
        assertThat(shipmentService.retry(id).getStatus()).isEqualTo("CANCELLED");
        verify(provider).cancel(any());
        assertThat(shipments.selectByAfterSaleId(id).getStatus()).isEqualTo("CANCELLED");
    }

    @Test
    void cancelAfterSale_retriesInterruptedCancellationAfterTimeout() {
        Long id = returnClaim("CANCEL_REQUESTED");
        jdbc.update("UPDATE trade_after_sale_return_shipment SET update_time = ? WHERE after_sale_id = ?",
                java.time.LocalDateTime.now().minusMinutes(10), id);
        when(sf.invoke(any(), eq("EXP_RECE_UPDATE_ORDER"), any())).thenThrow(new SfApiException("8037", "订单已消单"));

        afterSale.cancelAfterSale(1L, id);

        verify(sf).invoke(any(), eq("EXP_RECE_UPDATE_ORDER"), any());
        assertThat(shipments.selectByAfterSaleId(id).getStatus()).isEqualTo("CANCELLED");
        assertThat(claims.selectById(id).getStatus()).isEqualTo(AfterSaleStatusEnum.BUYER_CANCEL.getStatus());
    }

    @Test
    void cancelAfterSale_pickupDuringCancellationPreventsClosing() {
        Long id = returnClaim("PICKUP_PENDING");
        Long shipmentId = shipments.selectByAfterSaleId(id).getId();
        when(sf.invoke(any(), eq("EXP_RECE_UPDATE_ORDER"), any())).thenAnswer(invocation -> {
            shipmentService.syncStatus(shipmentId, "PICKED_UP", "pickup", "已揽收", null);
            return JsonNodeFactory.instance.objectNode().put("orderId", "YD-RET-1").put("resStatus", 2);
        });

        assertThatThrownBy(() -> afterSale.cancelAfterSale(1L, id)).isInstanceOf(ServiceException.class);
        assertThat(shipments.selectById(shipmentId).getStatus()).isEqualTo("PICKED_UP");
        assertThat(claims.selectById(id).getStatus()).isEqualTo(AfterSaleStatusEnum.BUYER_DELIVERY.getStatus());
        assertThat(items.selectById(11L).getAfterSaleId()).isEqualTo(id);
    }

    @Test
    void retry_earlyPickupKeepsWaybillFromLateCreateResponse() {
        Long id = returnClaim("CREATE_FAILED");
        var provider = mock(ReturnShipmentProvider.class);
        when(provider.isAvailable()).thenReturn(true);
        when(provider.create(any())).thenAnswer(invocation -> {
            var shipment = shipments.selectByAfterSaleId(id);
            shipmentService.syncStatus(shipment.getId(), "PICKED_UP", "pickup", "已揽收", null);
            return new ReturnShipmentProvider.Result(shipment.getProviderOrderNo(), "SF001", "PICKUP_PENDING", "{}");
        });
        setField(shipmentService, "returnShipmentProvider", provider);

        var result = shipmentService.retry(id);
        assertThat(result.getStatus()).isEqualTo("PICKED_UP");
        assertThat(result.getWaybillNo()).isEqualTo("SF001");
    }

    @Test
    void cancelAfterSale_timeoutKeepsClaimOpenAndAllowsRetry() {
        Long id = returnClaim("PICKUP_PENDING");
        when(sf.invoke(any(), any(), any())).thenThrow(new SfApiException("TIMEOUT", "timeout", true, null))
                .thenThrow(new SfApiException("8037", "订单已消单"));
        assertThatThrownBy(() -> afterSale.cancelAfterSale(1L, id)).isInstanceOf(ServiceException.class);
        assertThat(claims.selectById(id).getStatus()).isEqualTo(AfterSaleStatusEnum.SELLER_AGREE.getStatus());
        assertThat(items.selectById(11L).getAfterSaleId()).isEqualTo(id);
        assertThat(shipments.selectByAfterSaleId(id).getErrorCode()).isEqualTo("CANCEL_UNKNOWN");

        afterSale.cancelAfterSale(1L, id);
        verify(sf, times(2)).invoke(any(), eq("EXP_RECE_UPDATE_ORDER"), any());
        assertThat(shipments.selectByAfterSaleId(id).getStatus()).isEqualTo("CANCELLED");
        assertThat(shipments.selectByAfterSaleId(id).getErrorCode()).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"PICKED_UP", "IN_TRANSIT", "DELIVERED", "CANCEL_REQUESTED"})
    void cancelAfterSale_blocksNonCancellableShipment(String status) {
        Long id = returnClaim(status);
        assertThatThrownBy(() -> afterSale.cancelAfterSale(1L, id)).isInstanceOf(ServiceException.class);
        assertThat(items.selectById(11L).getAfterSaleId()).isEqualTo(id);
        verifyNoInteractions(sf);
    }

    @ParameterizedTest
    @ValueSource(strings = {"CANCELLED", "CREATE_FAILED", "NONE"})
    void cancelAfterSale_skipsInactiveShipment(String status) {
        Long id = returnClaim(status);
        afterSale.cancelAfterSale(1L, id);
        assertThat(items.selectById(11L).getAfterSaleId()).isNull();
        verifyNoInteractions(sf);
    }

    private Long returnClaim(String status) {
        Long id = apply(11);
        jdbc.update("UPDATE trade_after_sale SET way = 20, status = 20 WHERE id = ?", id);
        if (!"NONE".equals(status)) {
            jdbc.update("""
                    INSERT INTO trade_after_sale_return_shipment
                        (after_sale_id, account_id, provider, provider_order_no, status, idempotency_key)
                    VALUES (?, 9, 'SF', 'YD-RET-1', ?, 'pickup')
                    """, id, status);
        }
        var accounts = mock(TradeLogisticsAccountMapper.class);
        when(accounts.selectById(9L)).thenReturn(new TradeLogisticsAccountDO().setId(9L).setStatus(0));
        var provider = new SfReturnShipmentProvider();
        setField(provider, "enabled", true);
        setField(provider, "apiServiceCode", "EXP_RECE_CREATE_ORDER");
        setField(provider, "accountMapper", accounts);
        setField(provider, "openApiClient", sf);
        setField(shipmentService, "afterSaleMapper", claims);
        setField(shipmentService, "shipmentMapper", shipments);
        setField(shipmentService, "traceMapper", traces);
        setField(shipmentService, "returnShipmentProvider", provider);
        setField(shipmentService, "transactionManager", new DataSourceTransactionManager(dataSource));
        setField(afterSale, "returnShipmentMapper", shipments);
        setField(afterSale, "returnShipmentService", shipmentService);
        return id;
    }

    @Test
    void pendingShipment_followsApplicationCancellationRejectionAndMixedFulfillment() {
        assertPending(1, 11L);
        Long claim = apply(11);
        assertPending(0);
        assertThat(afterSale.getApplyingAfterSaleCount(1L)).isOne();
        afterSale.cancelAfterSale(1L, claim);
        assertPending(1, 11L);
        assertThat(items.selectById(11L).getAfterSaleId()).isNull();

        claim = apply(11);
        afterSale.disagreeAfterSale(2L, new AfterSaleDisagreeReqVO().setId(claim).setAuditReason("审核未通过"));
        assertPending(1, 11L);
        apply(11);
        insertItem(12, null);
        assertPending(1, 12L);
        jdbc.update("INSERT INTO trade_order_sub (id, order_id, no, user_id, merchant_id, status, product_count) "
                + "VALUES (9, 1, 'S9', 1, 1, 20, 1)");
        jdbc.update("UPDATE trade_order_item SET sub_order_id = 9 WHERE id = 12");
        assertPending(0);
    }

    @Test
    void refundApprovalAndAsyncSuccess_updateOrderItemOnceAndPreserveClaimLink() {
        jdbc.update("UPDATE trade_order SET pay_price = 120, delivery_price = 20 WHERE id = 1");
        Long id = apply(11);
        afterSale.agreeAfterSale(2L, id);
        when(pay.createRefund(any())).thenReturn(CommonResult.success(91L));
        afterSale.refundAfterSale(2L, "127.0.0.1", id);
        assertThat(claims.selectById(id).getStatus()).isEqualTo(40);
        assertThat(items.selectById(11L).getAfterSaleStatus()).isEqualTo(10);
        assertPending(0);
        when(pay.getRefund(92L)).thenReturn(CommonResult.success(null));
        assertThatThrownBy(() -> afterSale.updateAfterSaleRefunded(id, 1L, 92L)).isInstanceOf(ServiceException.class);
        when(pay.getRefund(91L)).thenReturn(CommonResult.success(new PayRefundRespDTO()
                .setStatus(PayRefundStatusEnum.SUCCESS.getStatus()).setMerchantOrderId("1")
                .setMerchantRefundId(id.toString()).setRefundPrice(100)));
        doAnswer(invocation -> {
            update.cancelOrderByAfterSale(invocation.getArgument(0), invocation.getArgument(1));
            return null;
        }).when(updateProxy).cancelOrderByAfterSale(any(), any());
        afterSale.updateAfterSaleRefunded(id, 1L, 91L);
        afterSale.updateAfterSaleRefunded(id, 1L, 91L);
        assertThat(claims.selectById(id).getStatus()).isEqualTo(50);
        assertThat(items.selectById(11L).getAfterSaleId()).isEqualTo(id);
        assertThat(items.selectById(11L).getAfterSaleStatus()).isEqualTo(20);
        assertThat(orders.selectById(1L).getStatus()).isEqualTo(40);
        assertThat(orders.selectById(1L).getRefundPrice()).isEqualTo(100);
        assertThat(afterSale.getApplyingAfterSaleCount(1L)).isZero();
        assertPending(0);
    }

    @Test
    void zeroRefundClosesClaimAndLeavesOtherOrderItemsPending() {
        jdbc.update("UPDATE trade_order SET pay_price = 0 WHERE id = 1");
        insertItem(12, null);
        Long id = apply(11);
        afterSale.agreeAfterSale(2L, id);
        // Return freight can use up the complete refund before payment is requested.
        AfterSaleReturnShipmentService freight = mock(AfterSaleReturnShipmentService.class);
        doAnswer(invocation -> {
            AfterSaleDO claim = invocation.getArgument(0);
            claim.setRefundPrice(0);
            claims.updateById(claim);
            return null;
        }).when(freight).applyRefundDeduction(any());
        setField(afterSale, "returnShipmentService", freight);
        afterSale.refundAfterSale(2L, "127.0.0.1", id);
        verifyNoInteractions(pay);
        assertThat(claims.selectById(id).getStatus()).isEqualTo(50);
        assertThat(items.selectById(11L).getAfterSaleStatus()).isEqualTo(20);
        assertThat(orders.selectById(1L).getRefundStatus()).isEqualTo(10);
        assertThat(orders.selectById(1L).getRefundPrice()).isZero();
        assertPending(1, 12L);
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, 0, 1, 99, 101})
    void paidItemRejectsAmountDifferentFromItsFullPrice(int amount) {
        AppAfterSaleCreateReqVO request = new AppAfterSaleCreateReqVO()
                .setOrderItemId(11L).setWay(10).setRefundPrice(amount).setApplyReason("退款");
        assertThatThrownBy(() -> afterSale.createAfterSale(1L, request))
                .isInstanceOf(ServiceException.class).hasMessage("申请退款金额错误");
        assertThat(items.selectById(11L).getAfterSaleId()).isNull();
    }

    @Test
    void pointsOnlyItemAcceptsZeroCashAndReturnsPointsOnce() {
        jdbc.update("UPDATE trade_order SET type = 4, pay_price = 0, use_point = 100 WHERE id = 1");
        jdbc.update("UPDATE trade_order_item SET pay_price = 0, use_point = 100 WHERE id = 11");
        AppAfterSaleCreateReqVO request = new AppAfterSaleCreateReqVO()
                .setOrderItemId(11L).setWay(10).setRefundPrice(0).setApplyReason("积分兑换退回");
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            assertThat(factory.getValidator().validate(request)).isEmpty();
        }

        MemberPointApi points = mock(MemberPointApi.class);
        int returnPoints = MemberPointBizTypeEnum.ORDER_USE_CANCEL_ITEM.getType();
        when(points.addPoint(1L, 100, returnPoints, "11")).thenReturn(CommonResult.success(true));
        MemberLevelApi levels = mock(MemberLevelApi.class);
        when(levels.reduceExperience(1L, 0, MemberExperienceBizTypeEnum.ORDER_GIVE_CANCEL_ITEM.getType(), "11"))
                .thenReturn(CommonResult.success(true));
        TradeMemberPointOrderHandler handler = new TradeMemberPointOrderHandler();
        setField(handler, "memberPointApi", points);
        setField(handler, "memberLevelApi", levels);
        setField(handler, "afterSaleService", afterSale);
        setField(update, "tradeOrderHandlers", List.of(handler));
        doAnswer(invocation -> {
            update.cancelOrderByAfterSale(invocation.getArgument(0), invocation.getArgument(1));
            return null;
        }).when(updateProxy).cancelOrderByAfterSale(any(), any());

        Long id = afterSale.createAfterSale(1L, request);
        afterSale.agreeAfterSale(2L, id);
        afterSale.refundAfterSale(2L, "127.0.0.1", id);
        assertThatThrownBy(() -> afterSale.refundAfterSale(2L, "127.0.0.1", id))
                .isInstanceOf(ServiceException.class);
        assertThat(claims.selectById(id).getStatus()).isEqualTo(50);
        assertThat(orders.selectById(1L).getRefundPoint()).isEqualTo(100);
        assertThat(orders.selectById(1L).getStatus()).isEqualTo(40);
        verify(points).addPoint(1L, 100, returnPoints, "11");
        verifyNoMoreInteractions(points);
        verifyNoInteractions(pay);
    }

    @Test
    void adminAfterSaleDetailKeepsOrderSnapshotAfterBuyerDeletion() {
        Long id = apply(11);
        jdbc.update("""
                UPDATE trade_order SET status = 40, receiver_name = '张三', receiver_mobile = '13800138000',
                    receiver_area_id = 510116, receiver_detail_address = '天府大道 1 号' WHERE id = 1
                """);
        update.deleteOrder(1L, 1L);
        assertThat(query.getOrder(1L, 1L)).isNull();

        var users = mock(MemberUserApi.class);
        when(users.getUser(1L)).thenReturn(CommonResult.success(null));
        var controller = new AfterSaleController();
        setField(controller, "afterSaleService", afterSale);
        setField(controller, "tradeOrderQueryService", query);
        setField(controller, "memberUserApi", users);
        setField(controller, "afterSaleLogService", mock(AfterSaleLogService.class));
        var security = mock(SecurityFrameworkService.class);
        setField(controller, "securityFrameworkService", security);

        var detail = controller.getOrderDetail(id).getCheckedData();
        assertThat(detail.getOrder()).isNotNull();
        assertThat(detail.getOrder().getNo()).isEqualTo("T1");
        assertThat(detail.getOrderItem().getId()).isEqualTo(11L);
        assertThat(JsonUtils.toJsonString(detail.getOrder())).doesNotContain("receiver", "张三", "13800138000", "天府大道");

        when(security.hasPermission("trade:order:query")).thenReturn(true);
        var order = controller.getOrderDetail(id).getCheckedData().getOrder();
        assertThat(JsonUtils.toJsonString(order)).contains(
                "\"receiverName\":\"张三\"", "\"receiverMobile\":\"13800138000\"",
                "\"receiverAreaName\":\"四川省 成都市 双流区\"", "\"receiverDetailAddress\":\"天府大道 1 号\"");
    }

    @Test
    void fastRefundEnabled_autoRefundsUnshippedRefundOnlyApplication() {
        when(configService.getTradeConfig()).thenReturn(new TradeConfigDO().setAfterSaleFastRefundEnabled(true));
        when(pay.createRefund(any())).thenReturn(CommonResult.success(9901L));

        Long id = apply(11);

        assertThat(claims.selectById(id).getStatus()).isEqualTo(AfterSaleStatusEnum.WAIT_REFUND.getStatus());
        assertThat(claims.selectById(id).getPayRefundId()).isEqualTo(9901L);
        verify(pay).createRefund(any());
        verify(afterSaleLogs, times(2)).createAfterSaleLog(any());
    }

    @Test
    void fastRefundWithoutConfig_keepsUnshippedRefundApplicationForManualReview() {
        Long id = apply(11);
        assertThat(claims.selectById(id).getStatus()).isEqualTo(AfterSaleStatusEnum.APPLY.getStatus());
        verifyNoInteractions(pay);
    }

    @Test
    void fastRefundDisabled_keepsUnshippedRefundApplicationForManualReview() {
        when(configService.getTradeConfig()).thenReturn(new TradeConfigDO().setAfterSaleFastRefundEnabled(false));

        Long id = apply(11);

        assertThat(claims.selectById(id).getStatus()).isEqualTo(AfterSaleStatusEnum.APPLY.getStatus());
        verifyNoInteractions(pay);
    }

    @ParameterizedTest
    @ValueSource(ints = {20, 30})
    void fastRefundEnabled_keepsShippedOrCompletedRefundApplicationForManualReview(int status) {
        when(configService.getTradeConfig()).thenReturn(new TradeConfigDO().setAfterSaleFastRefundEnabled(true));
        jdbc.update("INSERT INTO trade_order_sub (id, order_id, no, user_id, merchant_id, status, product_count) "
                + "VALUES (91, 1, 'S1', 1, 1, ?, 1)", status);
        jdbc.update("UPDATE trade_order_item SET sub_order_id = 91 WHERE id = 11");

        Long id = apply(11);

        assertThat(claims.selectById(id).getStatus()).isEqualTo(AfterSaleStatusEnum.APPLY.getStatus());
        verifyNoInteractions(pay);
    }

    @Test
    void fastRefundEnabled_keepsReturnAndRefundApplicationForManualReview() {
        when(configService.getTradeConfig()).thenReturn(new TradeConfigDO().setAfterSaleFastRefundEnabled(true));
        jdbc.update("INSERT INTO trade_order_sub (id, order_id, no, user_id, merchant_id, status, product_count) "
                + "VALUES (91, 1, 'S1', 1, 1, 20, 1)");
        jdbc.update("UPDATE trade_order_item SET sub_order_id = 91 WHERE id = 11");

        Long id = afterSale.createAfterSale(1L, new AppAfterSaleCreateReqVO()
                .setOrderItemId(11L).setWay(20).setRefundPrice(100).setApplyReason("退货退款"));

        assertThat(claims.selectById(id).getStatus()).isEqualTo(AfterSaleStatusEnum.APPLY.getStatus());
        verifyNoInteractions(pay);
    }

    @ParameterizedTest
    @ValueSource(ints = {10, 20})
    void completedOrderBlocksExpiredApplicationsEvenWhenRecentlyReviewed(int way) {
        jdbc.update("UPDATE trade_order SET status = 30, receive_time = ?, finish_time = ? WHERE id = 1",
                LocalDateTime.now().minusDays(16), LocalDateTime.now());
        assertThatThrownBy(() -> afterSale.createAfterSale(1L, new AppAfterSaleCreateReqVO()
                .setOrderItemId(11L).setWay(way).setRefundPrice(100).setApplyReason("退款")))
                .isInstanceOf(ServiceException.class).hasMessageContaining("超过售后申请期限");
        assertThat(items.selectById(11L).getAfterSaleStatus()).isZero();
        assertThat(claims.selectCount()).isZero();
    }

    @Test
    void expiredOrderReopensForAllMerchantsWithoutResettingClaims() {
        jdbc.update("UPDATE trade_order SET status = 30, receive_time = ?, product_count = 3 WHERE id = 1",
                LocalDateTime.now().minusDays(20));
        jdbc.update("INSERT INTO trade_order_sub (id, order_id, no, user_id, merchant_id, status, product_count) "
                + "VALUES (91, 1, 'S1', 1, 1, 30, 1), (92, 1, 'S2', 1, 2, 30, 2)");
        jdbc.update("UPDATE trade_order_item SET sub_order_id = 91 WHERE id = 11");
        insertItem(12, 92L);
        insertItem(13, 92L);
        jdbc.update("UPDATE trade_order_item SET after_sale_status = 20, after_sale_id = 99 WHERE id = 13");

        var start = LocalDateTime.now().withNano(0);
        update.reopenAfterSale(1L);
        var reopened = orders.selectById(1L);
        assertThat(reopened.getStatus()).isEqualTo(30);
        assertThat(reopened.getAfterSaleReopenUntil()).isBetween(start.plusDays(7), LocalDateTime.now().plusDays(7));
        assertThatThrownBy(() -> update.reopenAfterSale(1L)).isInstanceOf(ServiceException.class);
        assertThat(orders.selectById(1L).getAfterSaleReopenUntil()).isEqualTo(reopened.getAfterSaleReopenUntil());
        Long first = apply(11);
        assertThatThrownBy(() -> apply(11)).isInstanceOf(ServiceException.class);
        assertThatThrownBy(() -> apply(13)).isInstanceOf(ServiceException.class);
        assertThat(items.selectById(13L).getAfterSaleId()).isEqualTo(99L);
        afterSale.cancelAfterSale(1L, first);
        assertThat(apply(11)).isNotEqualTo(first);
        assertThat(claims.selectById(first).getStatus()).isEqualTo(AfterSaleStatusEnum.BUYER_CANCEL.getStatus());
        assertThat(apply(12)).isNotNull();
        verifyNoInteractions(pay);
    }

    @Test
    void missingReceiptRequiresReopeningAndAnExpiredGrantCanBeRenewed() {
        jdbc.update("UPDATE trade_order SET status = 30 WHERE id = 1");
        assertThatThrownBy(() -> apply(11)).isInstanceOf(ServiceException.class);
        update.reopenAfterSale(1L);
        Long first = apply(11);
        jdbc.update("UPDATE trade_order SET after_sale_reopen_until = ? WHERE id = 1", LocalDateTime.now().minusMinutes(1));
        assertThatThrownBy(() -> update.reopenAfterSale(1L)).isInstanceOf(ServiceException.class);
        afterSale.disagreeAfterSale(2L, new AfterSaleDisagreeReqVO().setId(first).setAuditReason("补充材料"));
        assertThatThrownBy(() -> apply(11)).isInstanceOf(ServiceException.class);
        update.reopenAfterSale(1L);
        assertThat(apply(11)).isNotEqualTo(first);
        assertThat(claims.selectById(first).getStatus()).isEqualTo(AfterSaleStatusEnum.SELLER_DISAGREE.getStatus());
    }

    @Test
    void onlyExpiredCompletedOrdersWithEligibleItemsCanReopen() {
        assertThatThrownBy(() -> update.reopenAfterSale(1L)).isInstanceOf(ServiceException.class);
        jdbc.update("UPDATE trade_order SET status = 30, receive_time = ? WHERE id = 1", LocalDateTime.now().minusDays(14));
        assertThatThrownBy(() -> update.reopenAfterSale(1L)).isInstanceOf(ServiceException.class);
        assertThat(apply(11)).isNotNull();
        jdbc.update("UPDATE trade_order SET receive_time = ? WHERE id = 1", LocalDateTime.now().minusDays(16));
        jdbc.update("UPDATE trade_order_item SET after_sale_status = 20 WHERE id = 11");
        assertThatThrownBy(() -> update.reopenAfterSale(1L)).isInstanceOf(ServiceException.class);
        assertThat(orders.selectById(1L).getAfterSaleReopenUntil()).isNull();
    }

    private Long apply(long itemId) {
        return afterSale.createAfterSale(1L, new AppAfterSaleCreateReqVO()
                .setOrderItemId(itemId).setWay(10).setRefundPrice(100).setApplyReason("退款"));
    }

    @Test
    void concurrentReopenRequestsGrantOnlyOneWindow() throws Exception {
        jdbc.update("UPDATE trade_order SET status = 30, receive_time = ? WHERE id = 1", LocalDateTime.now().minusDays(16));
        var tx = new TransactionTemplate(new DataSourceTransactionManager(dataSource));
        var ready = new CountDownLatch(2);
        var pool = Executors.newFixedThreadPool(2);
        try {
            var attempts = List.of(1, 2).stream().map(index -> pool.submit(() -> {
                ready.countDown();
                if (!ready.await(5, TimeUnit.SECONDS)) throw new AssertionError("requests did not start");
                try {
                    tx.executeWithoutResult(ignored -> update.reopenAfterSale(1L));
                    return true;
                } catch (ServiceException ex) {
                    assertThat(ex.getCode()).isEqualTo(1_011_000_054);
                    return false;
                }
            })).toList();
            assertThat(List.of(attempts.get(0).get(10, TimeUnit.SECONDS), attempts.get(1).get(10, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(true, false);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void concurrentRefundsAccumulateBothAmountsAndCloseTheOrder() throws Exception {
        insertItem(12, null);
        jdbc.update("UPDATE trade_order SET product_count = 2, pay_price = 200 WHERE id = 1");
        Long first = apply(11);
        Long second = apply(12);
        for (Long id : List.of(first, second)) {
            afterSale.agreeAfterSale(2L, id);
            when(pay.createRefund(any())).thenReturn(CommonResult.success(id + 1000));
            afterSale.refundAfterSale(2L, "127.0.0.1", id);
            when(pay.getRefund(id + 1000)).thenReturn(CommonResult.success(new PayRefundRespDTO()
                    .setStatus(PayRefundStatusEnum.SUCCESS.getStatus()).setMerchantOrderId("1")
                    .setMerchantRefundId(id.toString()).setRefundPrice(100)));
        }
        doAnswer(invocation -> {
            update.cancelOrderByAfterSale(invocation.getArgument(0), invocation.getArgument(1));
            return null;
        }).when(updateProxy).cancelOrderByAfterSale(any(), any());
        TransactionTemplate tx = new TransactionTemplate(new DataSourceTransactionManager(dataSource));
        CountDownLatch ready = new CountDownLatch(2);
        var pool = Executors.newFixedThreadPool(2);
        try {
            var callbacks = List.of(first, second).stream().map(id -> pool.submit(() -> {
                ready.countDown();
                if (!ready.await(5, TimeUnit.SECONDS)) throw new AssertionError("callbacks did not start");
                tx.executeWithoutResult(ignored -> afterSale.updateAfterSaleRefunded(id, 1L, id + 1000));
                return true;
            })).toList();
            for (var callback : callbacks) assertThat(callback.get(10, TimeUnit.SECONDS)).isTrue();
        } finally {
            pool.shutdownNow();
        }
        assertThat(orders.selectById(1L).getRefundPrice()).isEqualTo(200);
        assertThat(orders.selectById(1L).getRefundStatus()).isEqualTo(20);
        assertThat(orders.selectById(1L).getStatus()).isEqualTo(40);
        assertThat(items.selectListByOrderId(1L)).extracting(TradeOrderItemDO::getAfterSaleStatus)
                .containsExactly(20, 20);
    }

    @Test
    void refundedChildAllowsUnaffectedSiblingToShip() {
        jdbc.update("UPDATE trade_order SET product_count = 2, pay_price = 200 WHERE id = 1");
        jdbc.update("INSERT INTO trade_order_sub (id, order_id, no, user_id, merchant_id, status, product_count, refund_status) "
                + "VALUES (91, 1, 'S1', 1, 1, 10, 1, 0), (92, 1, 'S2', 1, 2, 10, 1, 0)");
        jdbc.update("UPDATE trade_order_item SET sub_order_id = 91 WHERE id = 11");
        insertItem(12, 92L);
        apply(11);
        TradeOrderDeliveryReqVO delivery = new TradeOrderDeliveryReqVO().setId(1L).setSubOrderId(91L).setLogisticsId(0L);
        assertThatThrownBy(() -> update.deliveryOrder(delivery)).isInstanceOf(ServiceException.class);
        update.updateOrderItemWhenAfterSaleSuccess(1L, 11L, 80);
        assertThat(subOrders.selectById(91L).getStatus()).isEqualTo(40);
        assertPending(1, 12L);
        setField(update, "tradeMessageService", mock(TradeMessageService.class));
        update.deliveryOrder(delivery.setSubOrderId(92L));
        assertThat(subOrders.selectById(92L).getStatus()).isEqualTo(20);
        assertThat(orders.selectById(1L).getStatus()).isEqualTo(20);
        assertPending(0);
    }

    @Test
    void failedPaymentAllowsOneRetryAndOldFailureCannotReopenIt() {
        insertItem(12, null);
        Long id = apply(11);
        afterSale.agreeAfterSale(2L, id);
        when(pay.createRefund(any())).thenReturn(CommonResult.success(91L), CommonResult.success(92L));
        afterSale.refundAfterSale(2L, "127.0.0.1", id);
        PayRefundRespDTO first = new PayRefundRespDTO().setId(91L).setStatus(0)
                .setMerchantOrderId("1").setMerchantRefundId(id.toString()).setRefundPrice(100);
        when(pay.getRefund(91L)).thenReturn(CommonResult.success(first));
        afterSale.refundAfterSale(2L, "127.0.0.1", id);
        verify(pay, times(1)).createRefund(any());

        first.setStatus(20);
        afterSale.updateAfterSaleRefunded(id, 1L, 91L);
        afterSale.refundAfterSale(2L, "127.0.0.1", id);
        String retryKey = id + "-retry-91";
        verify(pay).createRefund(argThat(req -> retryKey.equals(req.getMerchantRefundId())));
        assertThat(claims.selectById(id).getPayRefundId()).isEqualTo(92L);

        when(pay.getRefund(92L)).thenReturn(CommonResult.success(new PayRefundRespDTO().setId(92L).setStatus(10)
                .setMerchantOrderId("1").setMerchantRefundId(retryKey).setRefundPrice(100)));
        AfterSaleController controller = new AfterSaleController();
        setField(controller, "afterSaleService", afterSale);
        controller.updateAfterSaleRefunded(new PayRefundNotifyReqDTO().setMerchantOrderId("1")
                .setMerchantRefundId(retryKey).setPayRefundId(92L));
        afterSale.updateAfterSaleRefunded(id, 1L, 91L);
        assertThat(claims.selectById(id).getStatus()).isEqualTo(50);
        assertThat(orders.selectById(1L).getRefundPrice()).isEqualTo(100);
    }

    @Test
    void missingPaymentLinkRequiresMatchingApplicationBeforeCallbackRecovery() {
        insertItem(12, null);
        Long id = apply(11);
        afterSale.agreeAfterSale(2L, id);
        PayRefundRespDTO payment = new PayRefundRespDTO().setId(91L).setStatus(10)
                .setMerchantOrderId("1").setMerchantRefundId(id.toString()).setRefundPrice(100);
        when(pay.getRefund(91L)).thenReturn(CommonResult.success(payment));
        when(pay.getRefundByMerchantRefundId("mall", id.toString())).thenReturn(
                CommonResult.success(null), CommonResult.success(payment));
        assertThatThrownBy(() -> afterSale.updateAfterSaleRefunded(id, 1L, 91L)).isInstanceOf(ServiceException.class);
        assertThat(claims.selectById(id).getPayRefundId()).isNull();
        afterSale.updateAfterSaleRefunded(id, 1L, 91L);
        assertThat(claims.selectById(id).getPayRefundId()).isEqualTo(91L);
        assertThat(claims.selectById(id).getStatus()).isEqualTo(50);
    }

    @Test
    void refundedLineDoesNotPreventShippingTheRestOfItsFulfillmentOrder() {
        jdbc.update("INSERT INTO trade_order_sub (id, order_id, no, user_id, merchant_id, status, product_count, refund_status) "
                + "VALUES (91, 1, 'S1', 1, 1, 10, 2, 0)");
        jdbc.update("UPDATE trade_order_item SET sub_order_id = 91 WHERE id = 11");
        insertItem(12, 91L);
        apply(11);
        TradeOrderDeliveryReqVO delivery = new TradeOrderDeliveryReqVO().setId(1L).setSubOrderId(91L).setLogisticsId(0L);
        assertThatThrownBy(() -> update.deliveryOrder(delivery)).isInstanceOf(ServiceException.class);
        update.updateOrderItemWhenAfterSaleSuccess(1L, 11L, 100);
        assertThat(subOrders.selectById(91L).getAfterSaleStatus()).isZero();
        assertThat(subOrders.selectById(91L).getRefundStatus()).isEqualTo(10);
        assertPending(1, 12L);
        setField(update, "tradeMessageService", mock(TradeMessageService.class));
        update.deliveryOrder(delivery);
        assertThat(orders.selectById(1L).getStatus()).isEqualTo(20);
    }

    @Test
    void deliveredChildAcceptsReturnsAndLastPendingChildRefundCompletesParentShipment() {
        jdbc.update("INSERT INTO trade_order_sub (id, order_id, no, user_id, merchant_id, status, product_count, refund_status) "
                + "VALUES (91, 1, 'S1', 1, 1, 20, 1, 0), (92, 1, 'S2', 1, 2, 10, 1, 0)");
        jdbc.update("UPDATE trade_order_sub SET delivery_time = CURRENT_TIMESTAMP WHERE id = 91");
        jdbc.update("UPDATE trade_order_item SET sub_order_id = 91 WHERE id = 11");
        insertItem(12, 92L);
        assertThat(afterSale.createAfterSale(1L, new AppAfterSaleCreateReqVO()
                .setOrderItemId(11L).setWay(20).setRefundPrice(100).setApplyReason("退货"))).isNotNull();
        assertThatThrownBy(() -> afterSale.createAfterSale(1L, new AppAfterSaleCreateReqVO()
                .setOrderItemId(12L).setWay(20).setRefundPrice(100).setApplyReason("退货"))).isInstanceOf(ServiceException.class);

        TradeMessageService messages = mock(TradeMessageService.class);
        setField(update, "tradeMessageService", messages);
        apply(12);
        update.updateOrderItemWhenAfterSaleSuccess(1L, 12L, 100);
        assertThat(orders.selectById(1L).getStatus()).isEqualTo(20);
        verify(messages).sendMessageWhenDeliveryOrder(any());
    }

    private void insertItem(long id, Long subId) {
        jdbc.update("INSERT INTO trade_order_item (id, user_id, order_id, sub_order_id, spu_id, spu_name, sku_id, "
                + "count, price, discount_price, pay_price, after_sale_status) "
                + "VALUES (?, 1, 1, ?, 1, 'tea', 1, 1, 100, 0, 100, 0)", id, subId);
    }

    private void assertPending(int count, Long... itemIds) {
        assertThat(orders.selectCountByUserIdAndStatus(1L, 10, null)).isEqualTo(count);
        assertThat(orders.selectPage(new AppTradeOrderPageReqVO().setStatus(10), 1L).getTotal()).isEqualTo(count);
        TradeOrderPageReqVO admin = new TradeOrderPageReqVO().setStatus(10);
        assertThat(orders.selectPage(admin, Set.of()).getTotal()).isEqualTo(count);
        assertThat(query.getOrderSummary(admin).getOrderCount()).isEqualTo(count);
        if (count > 0) {
            assertThat(query.getOrderItemListByOrderId(1L)).filteredOn(TradeOrderItemDO::isPendingShipmentItem)
                    .extracting(TradeOrderItemDO::getId).containsExactlyInAnyOrder(itemIds);
        }
        assertThat(orders.selectCountByUserIdAndStatus(1L, null, null)).isOne();
    }
}
