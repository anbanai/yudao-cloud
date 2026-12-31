package cn.iocoder.yudao.module.trade.service.order;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.date.LocalDateTimeUtil;
import cn.hutool.core.lang.Assert;
import cn.hutool.core.map.MapUtil;
import cn.hutool.core.net.NetUtil;
import cn.hutool.core.util.ObjUtil;
import cn.hutool.core.util.ObjectUtil;
import cn.hutool.core.util.RandomUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.extra.spring.SpringUtil;
import cn.iocoder.yudao.framework.common.enums.UserTypeEnum;
import cn.iocoder.yudao.framework.common.util.json.JsonUtils;
import cn.iocoder.yudao.framework.common.util.number.MoneyUtils;
import cn.iocoder.yudao.module.member.api.address.MemberAddressApi;
import cn.iocoder.yudao.module.member.api.address.dto.MemberAddressRespDTO;
import cn.iocoder.yudao.module.member.api.config.MemberConfigApi;
import cn.iocoder.yudao.module.member.api.level.MemberLevelApi;
import cn.iocoder.yudao.module.member.enums.MemberExperienceBizTypeEnum;
import cn.iocoder.yudao.module.member.api.config.dto.MemberConfigRespDTO;
import cn.iocoder.yudao.module.member.enums.point.MemberPointGiveTimingEnum;
import cn.iocoder.yudao.module.pay.api.order.PayOrderApi;
import cn.iocoder.yudao.module.pay.api.order.dto.PayOrderCreateReqDTO;
import cn.iocoder.yudao.module.pay.api.order.dto.PayOrderRespDTO;
import cn.iocoder.yudao.module.pay.api.order.dto.PayOrderUpdatePriceReqDTO;
import cn.iocoder.yudao.module.pay.api.refund.PayRefundApi;
import cn.iocoder.yudao.module.pay.api.refund.dto.PayRefundCreateReqDTO;
import cn.iocoder.yudao.module.pay.api.refund.dto.PayRefundFundAllocationDTO;
import cn.iocoder.yudao.module.pay.api.refund.dto.PayRefundRespDTO;
import cn.iocoder.yudao.module.pay.enums.PayChannelEnum;
import cn.iocoder.yudao.module.pay.enums.order.PayOrderStatusEnum;
import cn.iocoder.yudao.module.pay.enums.refund.PayRefundStatusEnum;
import cn.iocoder.yudao.module.product.api.comment.ProductCommentApi;
import cn.iocoder.yudao.module.product.api.comment.dto.ProductCommentCreateReqDTO;
import cn.iocoder.yudao.module.promotion.api.combination.CombinationRecordApi;
import cn.iocoder.yudao.module.promotion.api.combination.dto.CombinationRecordRespDTO;
import cn.iocoder.yudao.module.promotion.enums.combination.CombinationRecordStatusEnum;
import cn.iocoder.yudao.module.system.api.social.SocialClientApi;
import cn.iocoder.yudao.module.system.api.social.dto.SocialWxaSubscribeMessageSendReqDTO;
import cn.iocoder.yudao.module.trade.controller.admin.order.vo.TradeOrderDeliveryReqVO;
import cn.iocoder.yudao.module.trade.controller.admin.order.vo.TradeOrderRefundReqVO;
import cn.iocoder.yudao.module.trade.controller.admin.order.vo.TradeOrderRemarkReqVO;
import cn.iocoder.yudao.module.trade.controller.admin.order.vo.TradeOrderSubMerchantRemarkReqVO;
import cn.iocoder.yudao.module.trade.controller.admin.order.vo.TradeOrderUpdateAddressReqVO;
import cn.iocoder.yudao.module.trade.controller.admin.order.vo.TradeOrderUpdatePriceReqVO;
import cn.iocoder.yudao.module.trade.controller.app.order.vo.AppTradeOrderBuyerRemarkUpdateReqVO;
import cn.iocoder.yudao.module.trade.controller.app.order.vo.AppTradeOrderCreateReqVO;
import cn.iocoder.yudao.module.trade.controller.app.order.vo.AppTradeOrderSettlementReqVO;
import cn.iocoder.yudao.module.trade.controller.app.order.vo.AppTradeOrderSettlementRespVO;
import cn.iocoder.yudao.module.trade.controller.app.order.vo.item.AppTradeOrderItemCommentCreateReqVO;
import cn.iocoder.yudao.module.trade.convert.order.TradeOrderConvert;
import cn.iocoder.yudao.module.trade.dal.dataobject.cart.CartDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.delivery.DeliveryExpressDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.delivery.DeliveryPickUpStoreDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderItemDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderSubDO;
import cn.iocoder.yudao.module.trade.dal.mysql.logistics.TradeLogisticsWaybillMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.logistics.TradeWechatLogisticsWaybillMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.order.TradeOrderItemMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.order.TradeOrderMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.order.TradeOrderSubMapper;
import cn.iocoder.yudao.module.trade.dal.redis.no.TradeNoRedisDAO;
import cn.iocoder.yudao.module.trade.enums.delivery.DeliveryTypeEnum;
import cn.iocoder.yudao.module.trade.enums.order.*;
import cn.iocoder.yudao.module.trade.framework.order.config.TradeOrderProperties;
import cn.iocoder.yudao.module.trade.framework.order.core.annotations.TradeOrderLog;
import cn.iocoder.yudao.module.trade.framework.order.core.utils.TradeOrderLogUtils;
import cn.iocoder.yudao.module.trade.service.aftersale.AfterSalePeriod;
import cn.iocoder.yudao.module.trade.service.cart.CartService;
import cn.iocoder.yudao.module.trade.service.delivery.DeliveryExpressService;
import cn.iocoder.yudao.module.trade.service.delivery.DeliveryPickUpStoreService;
import cn.iocoder.yudao.module.trade.service.message.TradeMessageService;
import cn.iocoder.yudao.module.trade.service.message.bo.TradeOrderMessageWhenDeliveryOrderReqBO;
import cn.iocoder.yudao.module.trade.service.order.handler.TradeOrderHandler;
import cn.iocoder.yudao.module.trade.service.price.TradePriceService;
import cn.iocoder.yudao.module.trade.service.price.bo.TradePriceCalculateReqBO;
import cn.iocoder.yudao.module.trade.service.price.bo.TradePriceCalculateRespBO;
import cn.iocoder.yudao.module.trade.service.price.calculator.TradePriceCalculatorHelper;
import jakarta.annotation.Resource;
import jakarta.validation.constraints.NotNull;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.framework.common.util.collection.CollectionUtils.*;
import static cn.iocoder.yudao.framework.common.util.date.LocalDateTimeUtils.minusTime;
import static cn.iocoder.yudao.framework.common.util.servlet.ServletUtils.getClientIP;
import static cn.iocoder.yudao.framework.web.core.util.WebFrameworkUtils.getTerminal;
import static cn.iocoder.yudao.module.trade.enums.ErrorCodeConstants.*;
import static cn.iocoder.yudao.module.trade.enums.MessageTemplateConstants.WXA_ORDER_DELIVERY;

/**
 * 交易订单【写】Service 实现类
 *
 * @author LeeYan9
 * @since 2022-08-26
 */
@Service
@Slf4j
public class TradeOrderUpdateServiceImpl implements TradeOrderUpdateService {

    @Resource
    private TradeOrderMapper tradeOrderMapper;
    @Resource
    private TradeOrderItemMapper tradeOrderItemMapper;

    @Resource
    private TradeOrderSubMapper tradeOrderSubMapper;
    @Resource
    private TradeLogisticsWaybillMapper waybillMapper;
    @Resource
    private TradeWechatLogisticsWaybillMapper wechatWaybillMapper;
    @Resource
    private MemberConfigApi memberConfigApi;
    @Resource
    private MemberLevelApi memberLevelApi;
    @Resource
    private cn.iocoder.yudao.module.trade.dal.mysql.order.TradePurchaseLockMapper tradePurchaseLockMapper;
    @Resource
    private TradeNoRedisDAO tradeNoRedisDAO;

    @Resource
    private List<TradeOrderHandler> tradeOrderHandlers;
    @Resource
    private TradeWechatShippingService tradeWechatShippingService;

    @Resource
    private CartService cartService;
    @Resource
    private TradePriceService tradePriceService;
    @Resource
    private DeliveryExpressService deliveryExpressService;
    @Resource
    private TradeMessageService tradeMessageService;
    @Resource
    private DeliveryPickUpStoreService pickUpStoreService;

    @Resource
    private PayOrderApi payOrderApi;
    @Resource
    private MemberAddressApi addressApi;
    @Resource
    private ProductCommentApi productCommentApi;
    @Resource
    public SocialClientApi socialClientApi;
    @Resource
    public PayRefundApi payRefundApi;
    @Resource
    private CombinationRecordApi combinationRecordApi;

    @Resource
    private TradeOrderProperties tradeOrderProperties;

    // =================== Order ===================

    @Override
    public AppTradeOrderSettlementRespVO settlementOrder(Long userId, AppTradeOrderSettlementReqVO settlementReqVO) {
        // 1. 获得收货地址
        MemberAddressRespDTO address = getAddress(userId, settlementReqVO.getAddressId());
        if (address != null) {
            settlementReqVO.setAddressId(address.getId());
        }

        // 2. 计算价格
        TradePriceCalculateRespBO calculateRespBO = calculatePrice(userId, settlementReqVO, false);

        // 3. 拼接返回
        return TradeOrderConvert.INSTANCE.convert(calculateRespBO, address);
    }

    /**
     * 获得用户地址
     *
     * @param userId    用户编号
     * @param addressId 地址编号
     * @return 地址
     */
    private MemberAddressRespDTO getAddress(Long userId, Long addressId) {
        if (addressId != null) {
            return addressApi.getAddress(addressId, userId).getCheckedData();
        }
        return addressApi.getDefaultAddress(userId).getCheckedData();
    }

    /**
     * 计算订单价格
     *
     * @param userId          用户编号
     * @param settlementReqVO 结算信息
     * @return 订单价格
     */
    private TradePriceCalculateRespBO calculatePrice(Long userId, AppTradeOrderSettlementReqVO settlementReqVO, boolean strict) {
        // 1. 如果来自购物车，则获得购物车的商品
        List<CartDO> cartList = cartService.getCartList(userId,
                convertSet(settlementReqVO.getItems(), AppTradeOrderSettlementReqVO.Item::getCartId));

        // 2. 计算价格
        TradePriceCalculateReqBO calculateReqBO = TradeOrderConvert.INSTANCE.convert(userId, settlementReqVO, cartList);
        calculateReqBO.setStrictCouponSelection(strict);
        calculateReqBO.getItems().forEach(item -> Assert.isTrue(item.getSelected(), // 防御性编程，保证都是选中的
                "商品({}) 未设置为选中", item.getSkuId()));
        return tradePriceService.calculateOrderPrice(calculateReqBO);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    @TradeOrderLog(operateType = TradeOrderOperateTypeEnum.MEMBER_CREATE)
    public TradeOrderDO createOrder(Long userId, AppTradeOrderCreateReqVO createReqVO) {
        Long tenantId = cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder.getRequiredTenantId();
        tradePurchaseLockMapper.ensureRow(tenantId, userId);
        tradePurchaseLockMapper.lock(tenantId, userId);
        // 1.1 价格计算
        TradePriceCalculateRespBO calculateRespBO = calculatePrice(userId, createReqVO, true);
        validateExpectedPrice(userId, createReqVO, calculateRespBO);
        // 1.2 构建订单
        TradeOrderDO order = buildTradeOrder(userId, createReqVO, calculateRespBO);
        List<TradeOrderItemDO> orderItems = buildTradeOrderItems(order, calculateRespBO);

        // 2. 订单创建前的逻辑
        tradeOrderHandlers.forEach(handler -> handler.beforeOrderCreate(order, orderItems));

        // 3. 保存订单
        tradeOrderMapper.insert(order);
        orderItems.forEach(orderItem -> orderItem.setOrderId(order.getId()));
        createSubOrders(order, orderItems, createReqVO.getMerchantRemarks());
        tradeOrderItemMapper.insertBatch(orderItems);

        // 4. 订单创建后的逻辑
        afterCreateTradeOrder(order, orderItems, createReqVO);
        return order;
    }

    /** 按商家创建履约订单，支付仍由主订单统一承载。 */
    private void createSubOrders(TradeOrderDO order, List<TradeOrderItemDO> orderItems, Map<Long, String> merchantRemarks) {
        orderItems.forEach(item -> {
            if (item.getMerchantId() == null || StrUtil.isBlank(item.getMerchantName())) {
                throw exception(ORDER_CREATE_MERCHANT_REQUIRED);
            }
        });
        for (TradeOrderSubOrderAssembler.Group group : TradeOrderSubOrderAssembler.assemble(order, orderItems, merchantRemarks)) {
            TradeOrderSubDO subOrder = group.subOrder()
                    .setNo(tradeNoRedisDAO.generate(TradeNoRedisDAO.TRADE_ORDER_NO_PREFIX));
            tradeOrderSubMapper.insert(subOrder);
            group.items().forEach(item -> item.setSubOrderId(subOrder.getId()));
        }
    }

    void validateExpectedPrice(Long userId, AppTradeOrderCreateReqVO createReqVO,
                               TradePriceCalculateRespBO calculateRespBO) {
        Integer actualPayPrice = calculateRespBO.getPrice().getPayPrice();
        Integer actualUsePoint = ObjectUtil.defaultIfNull(calculateRespBO.getUsePoint(), 0);
        boolean payPriceChanged = createReqVO.getExpectedPayPrice() != null
                && !Objects.equals(createReqVO.getExpectedPayPrice(), actualPayPrice);
        boolean usePointChanged = createReqVO.getExpectedUsePoint() != null
                && !Objects.equals(createReqVO.getExpectedUsePoint(), actualUsePoint);
        if (!payPriceChanged && !usePointChanged) {
            return;
        }
        log.warn("[validateExpectedPrice][用户({})订单价格快照不一致 expectedPayPrice={}, actualPayPrice={}, "
                        + "expectedUsePoint={}, actualUsePoint={}]", userId, createReqVO.getExpectedPayPrice(),
                actualPayPrice, createReqVO.getExpectedUsePoint(), actualUsePoint);
        throw exception(ORDER_CREATE_PRICE_CHANGED);
    }

    private TradeOrderDO buildTradeOrder(Long userId, AppTradeOrderCreateReqVO createReqVO,
                                         TradePriceCalculateRespBO calculateRespBO) {
        TradeOrderDO order = TradeOrderConvert.INSTANCE.convert(userId, createReqVO, calculateRespBO);
        order.setType(calculateRespBO.getType());
        order.setNo(tradeNoRedisDAO.generate(TradeNoRedisDAO.TRADE_ORDER_NO_PREFIX));
        order.setStatus(TradeOrderStatusEnum.UNPAID.getStatus());
        MemberConfigRespDTO memberConfig = memberConfigApi.getConfig().getCheckedData();
        Integer pointGiveTiming = memberConfig == null ? null : memberConfig.getPointTradeGiveTiming();
        order.setPointGiveTiming(pointGiveTiming == null ? MemberPointGiveTimingEnum.RECEIVE.getType() : pointGiveTiming);
        order.setRefundStatus(TradeOrderRefundStatusEnum.NONE.getStatus());
        order.setProductCount(getSumValue(calculateRespBO.getItems(), TradePriceCalculateRespBO.OrderItem::getCount, Integer::sum));
        order.setUserIp(getClientIP()).setTerminal(getTerminal());
        // 使用 + 赠送优惠券
        order.setGiveCouponTemplateCounts(calculateRespBO.getGiveCouponTemplateCounts());
        order.setPreSaleDays(calculateRespBO.getItems().stream().filter(item -> Boolean.TRUE.equals(item.getSelected()))
                .map(item -> item.getPreSaleDays() == null ? 0 : item.getPreSaleDays()).max(Integer::compareTo).orElse(0));
        // 支付 + 退款信息
        order.setAdjustPrice(0).setPayStatus(false);
        order.setRefundStatus(TradeOrderRefundStatusEnum.NONE.getStatus()).setRefundPrice(0);
        // 物流信息
        order.setDeliveryType(createReqVO.getDeliveryType());
        if (Objects.equals(createReqVO.getDeliveryType(), DeliveryTypeEnum.EXPRESS.getType())) {
            MemberAddressRespDTO address = addressApi.getAddress(createReqVO.getAddressId(), userId).getCheckedData();
            Assert.notNull(address, "地址({}) 不能为空", createReqVO.getAddressId()); // 价格计算时，已经计算
            order.setReceiverName(address.getName()).setReceiverMobile(address.getMobile())
                    .setReceiverAreaId(address.getAreaId()).setReceiverDetailAddress(address.getDetailAddress());
        } else if (Objects.equals(createReqVO.getDeliveryType(), DeliveryTypeEnum.PICK_UP.getType())) {
            order.setReceiverName(createReqVO.getReceiverName()).setReceiverMobile(createReqVO.getReceiverMobile());
            order.setPickUpVerifyCode(RandomUtil.randomNumbers(8)); // 随机一个核销码，长度为 8 位
        }
        return order;
    }

    private List<TradeOrderItemDO> buildTradeOrderItems(TradeOrderDO tradeOrderDO,
                                                        TradePriceCalculateRespBO calculateRespBO) {
        return TradeOrderConvert.INSTANCE.convertList(tradeOrderDO, calculateRespBO);
    }

    /**
     * 订单创建后，执行后置逻辑
     * <p>
     * 例如说：优惠劵的扣减、积分的扣减、支付单的创建等等
     *
     * @param order       订单
     * @param orderItems  订单项
     * @param createReqVO 创建订单请求
     */
    private void afterCreateTradeOrder(TradeOrderDO order, List<TradeOrderItemDO> orderItems,
                                       AppTradeOrderCreateReqVO createReqVO) {
        // 1. 执行订单创建后置处理器
        tradeOrderHandlers.forEach(handler -> handler.afterOrderCreate(order, orderItems));

        if (Boolean.TRUE.equals(order.getPayStatus()) && order.getPreSaleDays() != null && order.getPreSaleDays() > 0) {
            order.setPromisedDeliveryTime(order.getPayTime().plusDays(order.getPreSaleDays()));
            tradeOrderMapper.updateById(new TradeOrderDO().setId(order.getId()).setPromisedDeliveryTime(order.getPromisedDeliveryTime()));
        }

        // 2. 删除购物车商品
        Set<Long> cartIds = convertSet(createReqVO.getItems(), AppTradeOrderSettlementReqVO.Item::getCartId);
        if (CollUtil.isNotEmpty(cartIds)) {
            cartService.deleteCart(order.getUserId(), cartIds);
        }

        // 3. 生成预支付
        // 优惠券全额抵扣时，直接触发支付成功后的订单处理。
        if (order.getPayPrice() > 0) {
            createPayOrder(order, orderItems);
        } else if (Boolean.TRUE.equals(order.getPayStatus()) && CollUtil.isNotEmpty(order.getCouponIds())) {
            tradeOrderHandlers.forEach(handler -> handler.afterPayOrder(order, orderItems));
        }

        // 4. 插入订单日志
        TradeOrderLogUtils.setOrderInfo(order.getId(), null, order.getStatus());

        // TODO @LeeYan9: 是可以思考下, 订单的营销优惠记录, 应该记录在哪里, 微信讨论起来!
    }

    private void createPayOrder(TradeOrderDO order, List<TradeOrderItemDO> orderItems) {
        // 创建支付单，用于后续的支付
        PayOrderCreateReqDTO payOrderCreateReqDTO = TradeOrderConvert.INSTANCE.convert(
                order, orderItems, tradeOrderProperties);
        // The sub-orders were persisted before this method is called. Use their payment-time
        // amount snapshot so a later product or merchant change cannot affect fund allocation.
        payOrderCreateReqDTO.setDividePlan(TradeOrderConvert.INSTANCE.convertDividePlan(
                order, tradeOrderSubMapper.selectListByOrderId(order.getId()), orderItems));
        Long payOrderId = payOrderApi.createOrder(payOrderCreateReqDTO).getCheckedData();

        // 更新到交易单上
        tradeOrderMapper.updateById(new TradeOrderDO().setId(order.getId()).setPayOrderId(payOrderId));
        order.setPayOrderId(payOrderId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    @TradeOrderLog(operateType = TradeOrderOperateTypeEnum.MEMBER_PAY)
    public void updateOrderPaid(Long id, Long payOrderId) {
        // 1.1 校验订单是否存在
        TradeOrderDO order = validateOrderExists(id);
        // 1.2 校验订单已支付
        if (!TradeOrderStatusEnum.isUnpaid(order.getStatus()) || order.getPayStatus()) {
            // 特殊：支付单号相同，直接返回，说明重复回调
            if (ObjectUtil.equals(order.getPayOrderId(), payOrderId)) {
                log.warn("[updateOrderPaid][order({}) 已支付，且支付单号相同({})，直接返回]", order, payOrderId);
                return;
            }
            log.error("[updateOrderPaid][order({}) 支付单不匹配({})，请进行处理！order 数据是：{}]",
                    id, payOrderId, JsonUtils.toJsonString(order));
            throw exception(ORDER_UPDATE_PAID_FAIL_PAY_ORDER_ID_ERROR);
        }

        // 2. 校验支付订单的合法性
        PayOrderRespDTO payOrder = validatePayOrderPaid(order, payOrderId);
        LocalDateTime paidAt = payOrder.getSuccessTime() == null ? LocalDateTime.now() : payOrder.getSuccessTime();
        LocalDateTime promised = order.getPreSaleDays() != null && order.getPreSaleDays() > 0
                ? paidAt.plusDays(order.getPreSaleDays()) : null;

        // 3. 更新 TradeOrderDO 状态为已支付，等待发货
        int updateCount = tradeOrderMapper.updateByIdAndStatus(id, order.getStatus(),
                new TradeOrderDO().setStatus(TradeOrderStatusEnum.UNDELIVERED.getStatus()).setPayStatus(true)
                        .setPayTime(paidAt).setPromisedDeliveryTime(promised).setPayChannelCode(payOrder.getChannelCode()));
        if (updateCount == 0) {
            throw exception(ORDER_UPDATE_PAID_STATUS_NOT_UNPAID);
        }
        tradeOrderSubMapper.updateStatusByOrderId(id, TradeOrderStatusEnum.UNPAID.getStatus(),
                TradeOrderStatusEnum.UNDELIVERED.getStatus());

        // 4. 执行 TradeOrderHandler 的后置处理
        List<TradeOrderItemDO> orderItems = tradeOrderItemMapper.selectListByOrderId(id);
        tradeOrderHandlers.forEach(handler -> handler.afterPayOrder(order, orderItems));

        // 5. 记录订单日志
        TradeOrderLogUtils.setOrderInfo(order.getId(), order.getStatus(), TradeOrderStatusEnum.UNDELIVERED.getStatus());
        TradeOrderLogUtils.setUserInfo(order.getUserId(), UserTypeEnum.MEMBER.getValue());
    }

    @Override
    public void syncOrderPayStatusQuietly(Long id, Long payOrderId) {
        PayOrderRespDTO payOrder = payOrderApi.getOrder(payOrderId).getCheckedData();
        if (payOrder == null) {
            return;
        }
        if (!PayOrderStatusEnum.isSuccess(payOrder.getStatus())) {
            return;
        }
        try {
            getSelf().updateOrderPaid(id, payOrderId);
        } catch (Throwable e) {
            log.warn("[syncOrderPayStatusQuietly][id({}) payOrderId({}) 同步支付状态失败]", id, payOrderId, e);
        }
    }

    /**
     * 校验支付订单的合法性
     *
     * @param order      交易订单
     * @param payOrderId 支付订单编号
     * @return 支付订单
     */
    private PayOrderRespDTO validatePayOrderPaid(TradeOrderDO order, Long payOrderId) {
        // 1. 校验支付单是否存在
        PayOrderRespDTO payOrder = payOrderApi.getOrder(payOrderId).getCheckedData();
        if (payOrder == null) {
            log.error("[validatePayOrderPaid][order({}) payOrder({}) 不存在，请进行处理！]", order.getId(), payOrderId);
            throw exception(ORDER_NOT_FOUND);
        }

        // 2.1 校验支付单已支付
        if (!PayOrderStatusEnum.isSuccess(payOrder.getStatus())) {
            log.error("[validatePayOrderPaid][order({}) payOrder({}) 未支付，请进行处理！payOrder 数据是：{}]",
                    order.getId(), payOrderId, JsonUtils.toJsonString(payOrder));
            throw exception(ORDER_UPDATE_PAID_FAIL_PAY_ORDER_STATUS_NOT_SUCCESS);
        }
        // 2.2 校验支付金额一致
        if (ObjectUtil.notEqual(payOrder.getPrice(), order.getPayPrice())) {
            log.error("[validatePayOrderPaid][order({}) payOrder({}) 支付金额不匹配，请进行处理！order 数据是：{}，payOrder 数据是：{}]",
                    order.getId(), payOrderId, JsonUtils.toJsonString(order), JsonUtils.toJsonString(payOrder));
            throw exception(ORDER_UPDATE_PAID_FAIL_PAY_PRICE_NOT_MATCH);
        }
        // 2.2 校验支付订单匹配（二次）
        if (ObjectUtil.notEqual(payOrder.getMerchantOrderId(), order.getId().toString())) {
            log.error("[validatePayOrderPaid][order({}) 支付单不匹配({})，请进行处理！payOrder 数据是：{}]",
                    order.getId(), payOrderId, JsonUtils.toJsonString(payOrder));
            throw exception(ORDER_UPDATE_PAID_FAIL_PAY_ORDER_ID_ERROR);
        }
        return payOrder;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    @TradeOrderLog(operateType = TradeOrderOperateTypeEnum.ADMIN_DELIVERY)
    public void deliveryOrder(TradeOrderDeliveryReqVO deliveryReqVO) {
        // 1.1 校验并获得交易订单（可发货）
        TradeOrderDO order = validateOrderDeliverable(deliveryReqVO.getId());
        // 1.2 校验 deliveryType 是否为快递，是快递才可以发货
        if (ObjectUtil.notEqual(order.getDeliveryType(), DeliveryTypeEnum.EXPRESS.getType())) {
            throw exception(ORDER_DELIVERY_FAIL_DELIVERY_TYPE_NOT_EXPRESS);
        }

        // 多商家订单按商家履约订单独立发货；没有子单的数据继续走历史主订单逻辑。
        List<TradeOrderSubDO> subOrders = tradeOrderSubMapper.selectListByOrderId(order.getId());
        TradeOrderSubDO subOrder = null;
        if (!subOrders.isEmpty()) {
            if (deliveryReqVO.getSubOrderId() == null) {
                if (subOrders.size() > 1) {
                    throw exception(ORDER_DELIVERY_FAIL_SUB_ORDER_REQUIRED);
                }
                subOrder = subOrders.get(0);
            } else {
                subOrder = subOrders.stream().filter(item -> Objects.equals(item.getId(), deliveryReqVO.getSubOrderId()))
                        .findFirst().orElseThrow(() -> exception(ORDER_NOT_FOUND));
            }
            if (!TradeOrderStatusEnum.isUndelivered(subOrder.getStatus())) {
                throw exception(ORDER_DELIVERY_FAIL_STATUS_NOT_UNDELIVERED);
            }
        }

        if (!tradeOrderItemMapper.canShipOrderAfterRefund(order, subOrder)) {
            throw exception(ORDER_DELIVERY_FAIL_REFUND_STATUS_NOT_NONE);
        }

        // 2. 更新订单为已发货
        TradeOrderDO updateOrderObj = new TradeOrderDO();
        // 2.1 快递发货
        DeliveryExpressDO express = null;
        if (ObjectUtil.notEqual(deliveryReqVO.getLogisticsId(), TradeOrderDO.LOGISTICS_ID_NULL)) {
            express = deliveryExpressService.validateDeliveryExpress(deliveryReqVO.getLogisticsId());
            updateOrderObj.setLogisticsId(deliveryReqVO.getLogisticsId()).setLogisticsNo(deliveryReqVO.getLogisticsNo());
        } else {
            // 2.2 无需发货
            updateOrderObj.setLogisticsId(0L).setLogisticsNo("");
        }
        // 执行更新。子单发货后，只有全部子单发货才推进平台主订单状态。
        LocalDateTime deliveryTime = LocalDateTime.now();
        boolean parentDelivered = subOrder == null;
        updateOrderObj.setStatus(TradeOrderStatusEnum.DELIVERED.getStatus()).setDeliveryTime(deliveryTime);
        if (subOrder == null) {
            int updateCount = tradeOrderMapper.updateByIdAndStatus(order.getId(), order.getStatus(), updateOrderObj);
            if (updateCount == 0) {
                throw exception(ORDER_DELIVERY_FAIL_STATUS_NOT_UNDELIVERED);
            }
        } else {
            int updateCount = tradeOrderSubMapper.updateByIdAndStatus(subOrder.getId(), subOrder.getStatus(),
                    new TradeOrderSubDO().setStatus(TradeOrderStatusEnum.DELIVERED.getStatus())
                            .setLogisticsId(updateOrderObj.getLogisticsId()).setLogisticsNo(updateOrderObj.getLogisticsNo())
                            .setDeliveryTime(deliveryTime));
            if (updateCount == 0) {
                throw exception(ORDER_DELIVERY_FAIL_STATUS_NOT_UNDELIVERED);
            }
            Long deliveredSubOrderId = subOrder.getId();
            boolean allDelivered = subOrders.stream().allMatch(item -> Objects.equals(item.getId(), deliveredSubOrderId)
                    || TradeOrderStatusEnum.haveDelivered(item.getStatus())
                    || TradeOrderStatusEnum.isCanceled(item.getStatus()));
            if (allDelivered) {
                parentDelivered = true;
                if (subOrders.size() == 1) {
                    int parentUpdateCount = tradeOrderMapper.updateByIdAndStatus(order.getId(), order.getStatus(), updateOrderObj);
                    if (parentUpdateCount == 0) {
                        throw exception(ORDER_DELIVERY_FAIL_STATUS_NOT_UNDELIVERED);
                    }
                } else {
                    tradeOrderMapper.updateById(new TradeOrderDO().setId(order.getId())
                            .setStatus(TradeOrderStatusEnum.DELIVERED.getStatus()).setDeliveryTime(deliveryTime));
                }
            }
        }

        tradeWechatShippingService.enqueue(order, subOrder == null ? null : subOrder.getId(),
                express == null ? null : express.getCode(), updateOrderObj.getLogisticsNo());

        // 3. 记录订单日志
        Integer logStatus = !parentDelivered
                ? order.getStatus() : TradeOrderStatusEnum.DELIVERED.getStatus();
        TradeOrderLogUtils.setOrderInfo(order.getId(), order.getStatus(), logStatus,
                MapUtil.<String, Object>builder().put("expressName", express != null ? express.getName() : "")
                        .put("logisticsNo", express != null ? deliveryReqVO.getLogisticsNo() : "").build());

        if (parentDelivered) {
            order.setLogisticsId(updateOrderObj.getLogisticsId()).setLogisticsNo(updateOrderObj.getLogisticsNo())
                    .setStatus(updateOrderObj.getStatus()).setDeliveryTime(updateOrderObj.getDeliveryTime());
            notifyOrderDelivered(order);
        }
    }

    private void notifyOrderDelivered(TradeOrderDO order) {
        tradeMessageService.sendMessageWhenDeliveryOrder(new TradeOrderMessageWhenDeliveryOrderReqBO()
                .setOrderId(order.getId()).setUserId(order.getUserId()).setMessage(null));
        getSelf().sendDeliveryOrderMessage(order, new TradeOrderDeliveryReqVO().setId(order.getId())
                .setLogisticsId(order.getLogisticsId()).setLogisticsNo(order.getLogisticsNo()));
        tradeOrderHandlers.forEach(handler -> handler.afterDeliveryOrder(order));
    }

    @Async
    public void sendDeliveryOrderMessage(TradeOrderDO order, TradeOrderDeliveryReqVO deliveryReqVO) {
        // 构建并发送模版消息
        Long orderId = order.getId();
        socialClientApi.sendWxaSubscribeMessage(new SocialWxaSubscribeMessageSendReqDTO()
                .setUserId(order.getUserId()).setUserType(UserTypeEnum.MEMBER.getValue())
                .setTemplateTitle(WXA_ORDER_DELIVERY)
                .setPage("pages/order/detail?id=" + orderId) // 订单详情页
                .addMessage("character_string3", String.valueOf(orderId)) // 订单编号
                .addMessage("phrase6", TradeOrderStatusEnum.DELIVERED.getName()) // 订单状态
                .addMessage("date4", LocalDateTimeUtil.formatNormal(LocalDateTime.now()))// 发货时间
                .addMessage("character_string5", StrUtil.blankToDefault(deliveryReqVO.getLogisticsNo(), "-")) // 快递单号
                .addMessage("thing9", order.getReceiverDetailAddress())).checkError(); // 收货地址
    }

    /**
     * 校验交易订单满足被发货的条件
     * <p>
     * 1. 交易订单未发货
     *
     * @param id 交易订单编号
     * @return 交易订单
     */
    private TradeOrderDO validateOrderDeliverable(Long id) {
        TradeOrderDO order = tradeOrderMapper.selectByIdForUpdate(id);
        if (order == null) {
            throw exception(ORDER_NOT_FOUND);
        }
        if (!TradeOrderStatusEnum.isUndelivered(order.getStatus())) {
            throw exception(ORDER_DELIVERY_FAIL_STATUS_NOT_UNDELIVERED);
        }

        // 2. 执行 TradeOrderHandler 前置处理
        tradeOrderHandlers.forEach(handler -> handler.beforeDeliveryOrder(order));
        return order;
    }

    @NotNull
    private TradeOrderDO validateOrderExists(Long id) {
        // 校验订单是否存在
        TradeOrderDO order = tradeOrderMapper.selectById(id);
        if (order == null) {
            throw exception(ORDER_NOT_FOUND);
        }
        return order;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    @TradeOrderLog(operateType = TradeOrderOperateTypeEnum.MEMBER_RECEIVE)
    public void receiveOrderByMember(Long userId, Long id) {
        // 校验并获得交易订单（可收货）
        TradeOrderDO order = validateOrderReceivable(userId, id);
        boolean wechatReceiptRequired = tradeWechatShippingService.requiresReceiptVerification(order);
        if (wechatReceiptRequired && TradeOrderStatusEnum.isCompleted(order.getStatus())) {
            return;
        }
        if (!TradeOrderStatusEnum.isDelivered(order.getStatus())) {
            throw exception(ORDER_RECEIVE_FAIL_STATUS_NOT_DELIVERED);
        }
        if (wechatReceiptRequired) {
            if (!tradeWechatShippingService.verifyReceipt(order)) {
                throw exception(ORDER_WECHAT_RECEIPT_UNCONFIRMED);
            }
            // 自动收货与多个客户端回查可能同时成功。仅第一个事务执行收货后置处理。
            order = tradeOrderMapper.selectByIdForUpdate(id);
            if (order != null && TradeOrderStatusEnum.isCompleted(order.getStatus())) {
                return;
            }
            if (order == null || !TradeOrderStatusEnum.isDelivered(order.getStatus())) {
                throw exception(ORDER_RECEIVE_FAIL_STATUS_NOT_DELIVERED);
            }
        }
        receiveOrder0(order);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    @TradeOrderLog(operateType = TradeOrderOperateTypeEnum.WECHAT_RECEIVE_SYNC)
    public void syncWechatReceiptAfterClearing(Long orderId, Long payOrderId) {
        TradeOrderDO order = tradeOrderMapper.selectById(orderId);
        if (order == null || !Objects.equals(order.getPayOrderId(), payOrderId)
                || !TradeOrderStatusEnum.isDelivered(order.getStatus())
                || !tradeWechatShippingService.requiresReceiptVerification(order)
                || !tradeWechatShippingService.verifyReceipt(order)) {
            return;
        }
        order = tradeOrderMapper.selectByIdForUpdate(orderId);
        if (order == null || !TradeOrderStatusEnum.isDelivered(order.getStatus())
                || !Objects.equals(order.getPayOrderId(), payOrderId)) {
            return;
        }
        receiveOrder0(order);
    }

    @Override
    public int receiveOrderBySystem() {
        // 1. 查询过期的待支付订单
        LocalDateTime expireTime = minusTime(tradeOrderProperties.getReceiveExpireTime());
        List<TradeOrderDO> orders = tradeOrderMapper.selectListByStatusAndDeliveryTimeLt(
                TradeOrderStatusEnum.DELIVERED.getStatus(), expireTime);
        if (CollUtil.isEmpty(orders)) {
            return 0;
        }

        // 2. 遍历执行，逐个取消
        int count = 0;
        for (TradeOrderDO order : orders) {
            try {
                if (getSelf().receiveOrderBySystem(order)) {
                    count++;
                }
            } catch (Throwable e) {
                log.error("[receiveOrderBySystem][order({}) 自动收货订单异常]", order.getId(), e);
            }
        }
        return count;
    }

    /**
     * 自动收货单个订单
     *
     * @param order 订单
     */
    @Transactional(rollbackFor = Exception.class)
    @TradeOrderLog(operateType = TradeOrderOperateTypeEnum.SYSTEM_RECEIVE)
    public boolean receiveOrderBySystem(TradeOrderDO order) {
        if (tradeWechatShippingService.requiresReceiptVerification(order)) {
            if (!tradeWechatShippingService.verifyReceipt(order)) {
                return false;
            }
            order = tradeOrderMapper.selectByIdForUpdate(order.getId());
            if (order == null || !TradeOrderStatusEnum.isDelivered(order.getStatus())) {
                return false;
            }
        }
        receiveOrder0(order);
        return true;
    }

    /**
     * 收货订单的核心实现
     *
     * @param order 订单
     */
    private void receiveOrder0(TradeOrderDO order) {
        // 1. 更新 TradeOrderDO 状态为已完成
        LocalDateTime receiveTime = LocalDateTime.now();
        int updateCount = tradeOrderMapper.updateByIdAndStatus(order.getId(), order.getStatus(),
                new TradeOrderDO().setStatus(TradeOrderStatusEnum.COMPLETED.getStatus()).setReceiveTime(receiveTime));
        if (updateCount == 0) {
            throw exception(ORDER_RECEIVE_FAIL_STATUS_NOT_DELIVERED);
        }
        tradeOrderSubMapper.updateByOrderIdAndStatus(order.getId(), TradeOrderStatusEnum.DELIVERED.getStatus(),
                new TradeOrderSubDO().setStatus(TradeOrderStatusEnum.COMPLETED.getStatus()).setReceiveTime(receiveTime));

        // 2. 插入订单日志
        TradeOrderLogUtils.setOrderInfo(order.getId(), order.getStatus(), TradeOrderStatusEnum.COMPLETED.getStatus());

        // 3. 执行 TradeOrderHandler 后置处理
        order.setStatus(TradeOrderStatusEnum.COMPLETED.getStatus()).setReceiveTime(receiveTime);
        List<TradeOrderItemDO> orderItems = tradeOrderItemMapper.selectListByOrderId(order.getId());
        tradeOrderHandlers.forEach(handler -> handler.afterReceiveOrder(order, orderItems));
    }

    /**
     * 校验交易订单满足可售货的条件
     * <p>
     * 1. 交易订单待收货
     *
     * @param userId 用户编号
     * @param id     交易订单编号
     * @return 交易订单
     */
    private TradeOrderDO validateOrderReceivable(Long userId, Long id) {
        // 校验订单是否存在
        TradeOrderDO order = tradeOrderMapper.selectByIdAndUserId(id, userId);
        if (order == null) {
            throw exception(ORDER_NOT_FOUND);
        }
        return order;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    @TradeOrderLog(operateType = TradeOrderOperateTypeEnum.MEMBER_CANCEL)
    public void cancelOrderByMember(Long userId, Long id) {
        // 1.1 校验存在
        TradeOrderDO order = tradeOrderMapper.selectOrderByIdAndUserId(id, userId);
        if (order == null) {
            throw exception(ORDER_NOT_FOUND);
        }
        // 1.2 校验状态
        if (ObjectUtil.notEqual(order.getStatus(), TradeOrderStatusEnum.UNPAID.getStatus())) {
            throw exception(ORDER_CANCEL_FAIL_STATUS_NOT_UNPAID);
        }
        // 1.3 校验是否支持延迟（不允许取消）
        if (TradeOrderStatusEnum.isUnpaid(order.getStatus())) {
            PayOrderRespDTO payOrder = payOrderApi.getOrder(order.getPayOrderId()).getCheckedData();
            if (payOrder != null && PayOrderStatusEnum.isSuccess(payOrder.getStatus())) {
                log.warn("[cancelOrderByMember][order({}) 支付单已支付（支付回调延迟），不支持取消]", order.getId());
                throw exception(ORDER_CANCEL_FAIL_STATUS_NOT_UNPAID);
            }
        }

        // 2. 取消订单
        cancelOrder0(order, TradeOrderCancelTypeEnum.MEMBER_CANCEL);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    @TradeOrderLog(operateType = TradeOrderOperateTypeEnum.ADMIN_CANCEL)
    public void cancelOrderByAdmin(Long id, String reason) {
        TradeOrderDO order = tradeOrderMapper.selectByIdForUpdate(id);
        if (order == null) {
            throw exception(ORDER_NOT_FOUND);
        }
        if (!TradeOrderStatusEnum.isUnpaid(order.getStatus())
                && !TradeOrderStatusEnum.isUndelivered(order.getStatus())) {
            throw exception(ORDER_ADMIN_CANCEL_FAIL_STATUS);
        }
        if (TradeOrderRefundStatusEnum.NONE.getStatus().equals(order.getRefundStatus()) == false) {
            throw exception(ORDER_ADMIN_CANCEL_FAIL_STATUS);
        }

        cancelOrderWithRefund(order, TradeOrderCancelTypeEnum.ADMIN_CANCEL,
                StrUtil.blankToDefault(reason, "运营取消订单"), getClientIP());
    }

    private void cancelOrderWithRefund(TradeOrderDO order, TradeOrderCancelTypeEnum cancelType,
                                       String reason, String userIp) {
        boolean requiresRefund = Boolean.TRUE.equals(order.getPayStatus()) && order.getPayPrice() > 0;
        List<PayRefundFundAllocationDTO> allocation = null;
        if (requiresRefund && PayChannelEnum.YEEPAY_WX_LITE.getCode().equals(order.getPayChannelCode())) {
            allocation = buildCancelRefundAllocation(order);
        }
        cancelOrder0(order, cancelType);
        if (requiresRefund) {
            createOrderRefund(order, order.getPayPrice(), reason, "order-" + order.getId(), userIp, allocation);
        }
    }

    private List<PayRefundFundAllocationDTO> buildCancelRefundAllocation(TradeOrderDO order) {
        // 与支付时的分账快照一致：按商家子单实付退款，全额抵扣的子单没有资金明细。
        List<PayRefundFundAllocationDTO> allocations = new ArrayList<>();
        long total = 0;
        for (TradeOrderSubDO sub : tradeOrderSubMapper.selectListByOrderId(order.getId())) {
            if (sub.getId() == null || sub.getMerchantId() == null
                    || sub.getPayPrice() == null || sub.getPayPrice() < 0) {
                throw exception(ORDER_REFUND_FAIL_INVALID_ALLOCATION);
            }
            if (sub.getPayPrice() == 0) {
                continue;
            }
            allocations.add(new PayRefundFundAllocationDTO().setTradeOrderSubId(sub.getId())
                    .setMerchantId(sub.getMerchantId()).setAmount(sub.getPayPrice()));
            total += sub.getPayPrice();
        }
        if (total != order.getPayPrice()) {
            throw exception(ORDER_REFUND_FAIL_INVALID_ALLOCATION);
        }
        return allocations;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void refundOrderPartially(TradeOrderRefundReqVO reqVO, String userIp) {
        TradeOrderDO order = tradeOrderMapper.selectByIdForUpdate(reqVO.getId());
        if (order == null) {
            throw exception(ORDER_NOT_FOUND);
        }
        if (!Boolean.TRUE.equals(order.getPayStatus())) {
            throw exception(ORDER_REFUND_FAIL_NOT_PAID);
        }
        if (TradeOrderStatusEnum.isCanceled(order.getStatus())) {
            throw exception(ORDER_REFUND_FAIL_ALREADY_CANCELLED);
        }
        int refunded = order.getRefundPrice() == null ? 0 : order.getRefundPrice();
        int remaining = order.getPayPrice() - refunded;
        if (reqVO.getRefundPrice() > remaining) {
            throw exception(ORDER_REFUND_FAIL_AMOUNT_EXCEEDS_REMAINING);
        }
        int targetRefundPrice = refunded + reqVO.getRefundPrice();
        createOrderRefund(order, reqVO.getRefundPrice(), StrUtil.blankToDefault(reqVO.getReason(), "订单部分退款"),
                "order-" + order.getId() + "-partial-" + targetRefundPrice, userIp, null);
    }

    private void createOrderRefund(TradeOrderDO order, Integer refundPrice, String reason,
                                   String merchantRefundId, String userIp, List<PayRefundFundAllocationDTO> allocation) {
        payRefundApi.createRefund(new PayRefundCreateReqDTO()
                .setAppKey(tradeOrderProperties.getPayAppKey())
                .setUserIp(StrUtil.blankToDefault(userIp, NetUtil.getLocalhostStr()))
                .setUserId(order.getUserId()).setUserType(UserTypeEnum.MEMBER.getValue())
                .setMerchantOrderId(String.valueOf(order.getId()))
                .setMerchantRefundId(merchantRefundId)
                .setReason(reason).setPrice(refundPrice).setFundAllocation(allocation)).checkError();
    }

    @Override
    public int cancelOrderBySystem() {
        // 1. 查询过期的待支付订单
        LocalDateTime expireTime = minusTime(tradeOrderProperties.getPayExpireTime());
        List<TradeOrderDO> orders = tradeOrderMapper.selectListByStatusAndCreateTimeLt(
                TradeOrderStatusEnum.UNPAID.getStatus(), expireTime);
        if (CollUtil.isEmpty(orders)) {
            return 0;
        }

        // 2. 遍历执行，逐个取消
        int count = 0;
        for (TradeOrderDO order : orders) {
            try {
                getSelf().cancelOrderBySystem(order);
                count++;
            } catch (Throwable e) {
                log.error("[cancelOrderBySystem][order({}) 过期订单异常]", order.getId(), e);
            }
        }
        return count;
    }

    /**
     * 自动取消单个订单
     *
     * @param order 订单
     */
    @Transactional(rollbackFor = Exception.class)
    @TradeOrderLog(operateType = TradeOrderOperateTypeEnum.SYSTEM_CANCEL)
    public void cancelOrderBySystem(TradeOrderDO order) {
        // 校验是否支持延迟（不允许取消）
        if (TradeOrderStatusEnum.isUnpaid(order.getStatus())) {
            PayOrderRespDTO payOrder = payOrderApi.getOrder(order.getPayOrderId()).getCheckedData();
            if (payOrder != null && PayOrderStatusEnum.isSuccess(payOrder.getStatus())) {
                log.warn("[cancelOrderBySystem][order({}) 支付单已支付（支付回调延迟），不支持取消]", order.getId());
                return;
            }
        }

        cancelOrder0(order, TradeOrderCancelTypeEnum.PAY_TIMEOUT);
    }

    /**
     * 取消订单的核心实现
     *
     * @param order      订单
     * @param cancelType 取消类型
     */
    private void cancelOrder0(TradeOrderDO order, TradeOrderCancelTypeEnum cancelType) {
        // 1. 更新 TradeOrderDO 状态为已取消
        int updateCount = tradeOrderMapper.updateByIdAndStatus(order.getId(), order.getStatus(),
                new TradeOrderDO().setStatus(TradeOrderStatusEnum.CANCELED.getStatus())
                        .setCancelType(cancelType.getType()).setCancelTime(LocalDateTime.now()));
        if (updateCount == 0) {
            throw exception(ORDER_CANCEL_FAIL_STATUS_NOT_UNPAID);
        }
        tradeOrderSubMapper.updateByOrderId(order.getId(), new TradeOrderSubDO()
                .setStatus(TradeOrderStatusEnum.CANCELED.getStatus()));

        // 2. 执行 TradeOrderHandler 的后置处理
        List<TradeOrderItemDO> orderItems = tradeOrderItemMapper.selectListByOrderId(order.getId());
        tradeOrderHandlers.forEach(handler -> handler.afterCancelOrder(order, orderItems));

        // 3. 增加订单日志
        TradeOrderLogUtils.setOrderInfo(order.getId(), order.getStatus(), TradeOrderStatusEnum.CANCELED.getStatus());
    }

    /** 全部商品都完成售后时关闭订单。 */
    @TradeOrderLog(operateType = TradeOrderOperateTypeEnum.ADMIN_CANCEL_AFTER_SALE)
    public void cancelOrderByAfterSale(TradeOrderDO order, List<TradeOrderItemDO> orderItems) {
        tradeOrderMapper.updateById(new TradeOrderDO().setId(order.getId())
                .setStatus(TradeOrderStatusEnum.CANCELED.getStatus())
                .setCancelType(TradeOrderCancelTypeEnum.AFTER_SALE_CLOSE.getType()).setCancelTime(LocalDateTime.now()));
        tradeOrderSubMapper.updateByOrderId(order.getId(), new TradeOrderSubDO()
                .setStatus(TradeOrderStatusEnum.CANCELED.getStatus()));

        // 2. 执行 TradeOrderHandler 的后置处理
        tradeOrderHandlers.forEach(handler -> handler.afterCancelOrder(order, orderItems));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    @TradeOrderLog(operateType = TradeOrderOperateTypeEnum.MEMBER_DELETE)
    public void deleteOrder(Long userId, Long id) {
        // 1.1 校验存在
        TradeOrderDO order = tradeOrderMapper.selectOrderByIdAndUserId(id, userId);
        if (order == null) {
            throw exception(ORDER_NOT_FOUND);
        }
        // 1.2 校验状态
        if (ObjectUtil.notEqual(order.getStatus(), TradeOrderStatusEnum.CANCELED.getStatus())) {
            throw exception(ORDER_DELETE_FAIL_STATUS_NOT_CANCEL);
        }
        // 2. 删除订单
        tradeOrderMapper.deleteById(id);
        tradeOrderSubMapper.deleteByOrderId(id);

        // 3. 记录日志
        TradeOrderLogUtils.setOrderInfo(order.getId(), order.getStatus(), order.getStatus());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateBuyerRemark(Long userId, AppTradeOrderBuyerRemarkUpdateReqVO reqVO) {
        // 与顺丰、微信制单事务共用主单锁，锁定后再检查所有相关包裹。
        TradeOrderDO order = tradeOrderMapper.selectByIdForUpdate(reqVO.getId());
        if (order == null || userId == null || !userId.equals(order.getUserId())) {
            throw exception(ORDER_NOT_FOUND);
        }
        var parcels = tradeOrderSubMapper.selectListByOrderIdForUpdate(order.getId()).stream()
                .filter(sub -> reqVO.getMerchantId().equals(sub.getMerchantId())).toList();
        if (parcels.isEmpty()) {
            throw exception(ORDER_NOT_FOUND);
        }
        if (!getEditableBuyerRemarkMerchantIds(order, parcels).contains(reqVO.getMerchantId())) {
            throw exception(ORDER_REMARK_LOCKED);
        }
        tradeOrderSubMapper.updateBuyerRemark(parcels.stream().map(TradeOrderSubDO::getId).toList(),
                StrUtil.trimToNull(reqVO.getBuyerRemark()));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    @TradeOrderLog(operateType = TradeOrderOperateTypeEnum.ADMIN_UPDATE_REMARK)
    public void updateSubOrderMerchantRemark(TradeOrderSubMerchantRemarkReqVO reqVO) {
        TradeOrderDO order = tradeOrderMapper.selectByIdForUpdate(reqVO.getId());
        if (order == null) {
            throw exception(ORDER_NOT_FOUND);
        }
        var parcel = tradeOrderSubMapper.selectListByOrderIdForUpdate(order.getId()).stream()
                .filter(sub -> reqVO.getSubOrderId().equals(sub.getId())).findFirst()
                .orElseThrow(() -> exception(ORDER_NOT_FOUND));
        if (!getEditableMerchantRemarkSubOrderIds(List.of(order), List.of(parcel)).contains(parcel.getId())) {
            throw exception(ORDER_REMARK_LOCKED);
        }
        tradeOrderSubMapper.updateMerchantRemark(parcel.getId(), StrUtil.trimToNull(reqVO.getMerchantRemark()));
        TradeOrderLogUtils.setOrderInfo(order.getId(), order.getStatus(), order.getStatus());
    }

    @Override
    public Set<Long> getEditableBuyerRemarkMerchantIds(TradeOrderDO order, List<TradeOrderSubDO> subOrders) {
        Set<Long> editable = getEditableMerchantRemarkSubOrderIds(List.of(order), subOrders);
        // 买家按商家填写，同一商家只有在所有包裹均可修改时才可更新。
        Set<Long> merchants = new HashSet<>();
        Set<Long> locked = new HashSet<>();
        for (TradeOrderSubDO sub : subOrders) {
            if (sub.getMerchantId() != null) {
                (editable.contains(sub.getId()) ? merchants : locked).add(sub.getMerchantId());
            }
        }
        merchants.removeAll(locked);
        return merchants;
    }

    @Override
    public Set<Long> getEditableMerchantRemarkSubOrderIds(List<TradeOrderDO> orders, List<TradeOrderSubDO> subOrders) {
        Set<Long> pendingOrders = new HashSet<>();
        for (TradeOrderDO order : orders) {
            if (!Boolean.TRUE.equals(order.getDeleted()) && (TradeOrderStatusEnum.isUnpaid(order.getStatus())
                    || TradeOrderStatusEnum.isUndelivered(order.getStatus()))) {
                pendingOrders.add(order.getId());
            }
        }
        if (pendingOrders.isEmpty() || subOrders.isEmpty()) {
            return Set.of();
        }
        Set<Long> lockedParcels = new HashSet<>();
        for (var bill : waybillMapper.selectRemarkLocks(pendingOrders)) {
            if (bill.getSubOrderId() == null) {
                pendingOrders.remove(bill.getOrderId());
            } else {
                lockedParcels.add(bill.getSubOrderId());
            }
        }
        if (!pendingOrders.isEmpty()) {
            wechatWaybillMapper.selectRemarkLocks(pendingOrders).forEach(bill -> pendingOrders.remove(bill.getOrderId()));
        }
        Set<Long> editable = new HashSet<>();
        for (TradeOrderSubDO sub : subOrders) {
            if (pendingOrders.contains(sub.getOrderId()) && !Boolean.TRUE.equals(sub.getDeleted())
                    && !lockedParcels.contains(sub.getId()) && sub.getDeliveryTime() == null
                    && StrUtil.isBlank(sub.getLogisticsNo()) && (TradeOrderStatusEnum.isUnpaid(sub.getStatus())
                    || TradeOrderStatusEnum.isUndelivered(sub.getStatus()))) {
                editable.add(sub.getId());
            }
        }
        return editable;
    }

    @Override
    @TradeOrderLog(operateType = TradeOrderOperateTypeEnum.ADMIN_UPDATE_REMARK)
    public void updateOrderRemark(TradeOrderRemarkReqVO reqVO) {
        TradeOrderDO existing = validateOrderExists(reqVO.getId());
        tradeOrderMapper.updateById(TradeOrderConvert.INSTANCE.convert(reqVO));
        TradeOrderLogUtils.setOrderInfo(existing.getId(), existing.getStatus(), existing.getStatus());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    @TradeOrderLog(operateType = TradeOrderOperateTypeEnum.ADMIN_UPDATE_PRICE)
    public void updateOrderPrice(TradeOrderUpdatePriceReqVO reqVO) {
        // 1.1 校验交易订单
        TradeOrderDO order = tradeOrderMapper.selectByIdForUpdate(reqVO.getId());
        if (order == null) {
            throw exception(ORDER_NOT_FOUND);
        }
        if (order.getPayStatus()) {
            throw exception(ORDER_UPDATE_PRICE_FAIL_PAID);
        }
        // 1.2 校验调价金额是否变化
        if (!TradeOrderStatusEnum.isUnpaid(order.getStatus())) {
            throw exception(ORDER_UPDATE_PRICE_FAIL_STATUS);
        }
        if (order.getAdjustPrice() != 0) {
            throw exception(ORDER_UPDATE_PRICE_FAIL_ALREADY);
        }
        // 1.3 支付价格不能为 0
        int newPayPrice = order.getPayPrice() + reqVO.getAdjustPrice();
        if (newPayPrice <= 0) {
            throw exception(ORDER_UPDATE_PRICE_FAIL_PRICE_ERROR);
        }

        // 2. 更新订单
        tradeOrderMapper.updateById(new TradeOrderDO().setId(order.getId())
                .setAdjustPrice(reqVO.getAdjustPrice() + order.getAdjustPrice()).setPayPrice(newPayPrice));

        // 3. 更新 TradeOrderItem，需要做 adjustPrice 的分摊
        List<TradeOrderItemDO> orderOrderItems = tradeOrderItemMapper.selectListByOrderId(order.getId());
        List<Integer> dividePrices = TradePriceCalculatorHelper.dividePrice2(orderOrderItems, reqVO.getAdjustPrice());
        List<TradeOrderItemDO> updateItems = new ArrayList<>();
        for (int i = 0; i < orderOrderItems.size(); i++) {
            TradeOrderItemDO item = orderOrderItems.get(i);
            item.setAdjustPrice(item.getAdjustPrice() + dividePrices.get(i))
                    .setPayPrice(item.getPayPrice() + dividePrices.get(i));
            updateItems.add(new TradeOrderItemDO().setId(item.getId())
                    .setAdjustPrice(item.getAdjustPrice()).setPayPrice(item.getPayPrice()));
        }
        tradeOrderItemMapper.updateBatch(updateItems);
        List<TradeOrderSubDO> subOrders = syncSubOrderAmounts(order.getId(), orderOrderItems);

        // 4. 更新支付订单
        if (subOrders.isEmpty()) {
            payOrderApi.updatePayOrderPrice(order.getPayOrderId(), newPayPrice).checkError();
        } else {
            payOrderApi.updatePayOrderPriceWithDividePlan(new PayOrderUpdatePriceReqDTO()
                    .setId(order.getPayOrderId()).setPayPrice(newPayPrice)
                    .setDividePlan(TradeOrderConvert.INSTANCE.convertDividePlan(order, subOrders, orderOrderItems))).checkError();
        }

        // 5. 记录订单日志
        TradeOrderLogUtils.setOrderInfo(order.getId(), order.getStatus(), order.getStatus(),
                MapUtil.<String, Object>builder().put("oldPayPrice", MoneyUtils.fenToYuanStr(order.getPayPrice()))
                        .put("adjustPrice", MoneyUtils.fenToYuanStr(reqVO.getAdjustPrice()))
                        .put("newPayPrice", MoneyUtils.fenToYuanStr(newPayPrice)).build());
    }

    /** 调价后同步商家履约订单金额，保证主订单与履约订单快照一致。 */
    private List<TradeOrderSubDO> syncSubOrderAmounts(Long orderId, List<TradeOrderItemDO> orderItems) {
        List<TradeOrderSubDO> subOrders = tradeOrderSubMapper.selectListByOrderId(orderId);
        if (subOrders.isEmpty()) {
            return subOrders;
        }
        Map<Long, List<TradeOrderItemDO>> itemsBySubOrder = new java.util.HashMap<>();
        orderItems.forEach(item -> itemsBySubOrder.computeIfAbsent(item.getSubOrderId(),
                ignored -> new ArrayList<>()).add(item));
        TradeOrderDO order = new TradeOrderDO().setId(orderId);
        for (TradeOrderSubDO existing : subOrders) {
            List<TradeOrderItemDO> items = itemsBySubOrder.get(existing.getId());
            if (items == null) {
                continue;
            }
            TradeOrderSubDO calculated = TradeOrderSubOrderAssembler.assemble(order, items).get(0).subOrder();
            existing.setPayPrice(calculated.getPayPrice());
            tradeOrderSubMapper.updateById(new TradeOrderSubDO().setId(existing.getId())
                    .setProductCount(calculated.getProductCount()).setTotalPrice(calculated.getTotalPrice())
                    .setDiscountPrice(calculated.getDiscountPrice()).setCouponPrice(calculated.getCouponPrice())
                    .setPointPrice(calculated.getPointPrice()).setVipPrice(calculated.getVipPrice())
                    .setAdjustPrice(calculated.getAdjustPrice()).setDeliveryPrice(calculated.getDeliveryPrice())
                    .setPayPrice(calculated.getPayPrice()));
        }
        return subOrders;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    @TradeOrderLog(operateType = TradeOrderOperateTypeEnum.ADMIN_UPDATE_ADDRESS)
    public void updateOrderAddress(TradeOrderUpdateAddressReqVO reqVO) {
        TradeOrderDO order = tradeOrderMapper.selectByIdForUpdate(reqVO.getId());
        if (order == null) {
            throw exception(ORDER_NOT_FOUND);
        }
        if (!TradeOrderStatusEnum.isUndelivered(order.getStatus())) {
            throw exception(ORDER_UPDATE_ADDRESS_FAIL_STATUS_NOT_DELIVERED);
        }
        // 拆单订单可能已有部分包裹发货，此时主单仍是待发货。
        boolean partiallyDelivered = tradeOrderSubMapper.selectListByOrderId(order.getId()).stream()
                .anyMatch(sub -> sub.getDeliveryTime() != null || TradeOrderStatusEnum.isDelivered(sub.getStatus())
                        || TradeOrderStatusEnum.isCompleted(sub.getStatus()));
        var wechatWaybill = wechatWaybillMapper.selectByOrderId(order.getId());
        if (partiallyDelivered || waybillMapper.selectActiveByOrderId(order.getId()) != null
                || (wechatWaybill != null && List.of("CREATING", "CREATED", "UNKNOWN").contains(wechatWaybill.getStatus()))) {
            throw exception(ORDER_UPDATE_ADDRESS_FAIL_SHIPMENT_STARTED);
        }

        // 更新
        tradeOrderMapper.updateById(TradeOrderConvert.INSTANCE.convert(reqVO));

        // 记录订单日志
        TradeOrderLogUtils.setOrderInfo(order.getId(), order.getStatus(), order.getStatus());
    }

    @Override
    @TradeOrderLog(operateType = TradeOrderOperateTypeEnum.ADMIN_PICK_UP_RECEIVE)
    public void pickUpOrderByAdmin(Long userId, Long id) {
        getSelf().pickUpOrder(userId, tradeOrderMapper.selectById(id));
    }

    @Override
    @TradeOrderLog(operateType = TradeOrderOperateTypeEnum.ADMIN_PICK_UP_RECEIVE)
    public void pickUpOrderByAdmin(Long userId, String pickUpVerifyCode) {
        getSelf().pickUpOrder(userId, tradeOrderMapper.selectOneByPickUpVerifyCode(pickUpVerifyCode));
    }

    @Override
    public TradeOrderDO getByPickUpVerifyCode(String pickUpVerifyCode) {
        return tradeOrderMapper.selectOneByPickUpVerifyCode(pickUpVerifyCode);
    }

    @Transactional(rollbackFor = Exception.class)
    public void pickUpOrder(Long userId, TradeOrderDO order) {
        if (order == null) {
            throw exception(ORDER_NOT_FOUND);
        }
        if (ObjUtil.notEqual(DeliveryTypeEnum.PICK_UP.getType(), order.getDeliveryType())) {
            throw exception(ORDER_RECEIVE_FAIL_DELIVERY_TYPE_NOT_PICK_UP);
        }
        if (!TradeOrderStatusEnum.isUndelivered(order.getStatus())) {
            throw exception(ORDER_PICK_UP_FAIL_STATUS_NOT_UNDELIVERED);
        }
        // 情况一：如果是拼团订单，则校验拼团是否成功
        if (TradeOrderTypeEnum.isCombination(order.getType())) {
            CombinationRecordRespDTO combinationRecord = combinationRecordApi.getCombinationRecordByOrderId(
                    order.getUserId(), order.getId()).getCheckedData();
            if (!CombinationRecordStatusEnum.isSuccess(combinationRecord.getStatus())) {
                throw exception(ORDER_PICK_UP_FAIL_COMBINATION_NOT_SUCCESS);
            }
        }
        DeliveryPickUpStoreDO deliveryPickUpStore = pickUpStoreService.getDeliveryPickUpStore(order.getPickUpStoreId());
        if (deliveryPickUpStore == null
                || !CollUtil.contains(deliveryPickUpStore.getVerifyUserIds(), userId)) {
            throw exception(ORDER_PICK_UP_FAIL_NOT_VERIFY_USER);
        }

        if (tradeWechatShippingService.isEnabledForOrder(order)) {
            List<TradeOrderSubDO> subOrders = tradeOrderSubMapper.selectListByOrderId(order.getId());
            if (subOrders.isEmpty()) {
                tradeWechatShippingService.enqueue(order, null, null, null);
            } else {
                subOrders.stream().filter(sub -> !TradeOrderStatusEnum.isCanceled(sub.getStatus()))
                        .forEach(sub -> tradeWechatShippingService.enqueue(order, sub.getId(), null, null));
            }
        }
        receiveOrder0(order);
    }

    // =================== Order Item ===================

    @Override
    @Transactional(rollbackFor = Exception.class)
    @TradeOrderLog(operateType = TradeOrderOperateTypeEnum.ADMIN_REOPEN_AFTER_SALE)
    public void reopenAfterSale(Long id) {
        TradeOrderDO order = tradeOrderMapper.selectByIdForUpdate(id);
        if (order == null) {
            throw exception(ORDER_NOT_FOUND);
        }
        LocalDateTime now = LocalDateTime.now().withNano(0);
        if (!AfterSalePeriod.canReopen(order, tradeOrderItemMapper.selectListByOrderId(id), now)) {
            throw exception(ORDER_AFTER_SALE_REOPEN_DENIED);
        }
        LocalDateTime until = now.plusDays(7);
        tradeOrderMapper.updateById(new TradeOrderDO().setId(id).setAfterSaleReopenUntil(until));
        TradeOrderLogUtils.setOrderInfo(id, order.getStatus(), order.getStatus(),
                Map.of("until", LocalDateTimeUtil.formatNormal(until)));
    }

    @Override
    public void updateOrderItemWhenAfterSaleCreate(Long orderId, Long id, Long afterSaleId) {
        TradeOrderDO order = tradeOrderMapper.selectByIdForUpdate(orderId);
        if (order == null) {
            throw exception(ORDER_NOT_FOUND);
        }
        if (!TradeOrderStatusEnum.havePaid(order.getStatus())) {
            throw exception(AFTER_SALE_CREATE_FAIL_ORDER_STATUS_CANCELED);
        }
        // 申请可能在等待主订单锁时过期，按锁内读取的截止时间再次校验。
        if (AfterSalePeriod.isExpired(order, LocalDateTime.now())) {
            throw exception(AFTER_SALE_CREATE_FAIL_EXPIRED);
        }
        // 更新订单项
        updateOrderItemAfterSaleStatus(id, TradeOrderItemAfterSaleStatusEnum.NONE.getStatus(),
                TradeOrderItemAfterSaleStatusEnum.APPLY.getStatus(), afterSaleId);
        TradeOrderItemDO item = tradeOrderItemMapper.selectById(id);
        if (item != null && item.getSubOrderId() != null) {
            tradeOrderSubMapper.updateById(new TradeOrderSubDO().setId(item.getSubOrderId())
                    .setAfterSaleStatus(TradeOrderItemAfterSaleStatusEnum.APPLY.getStatus()));
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateOrderItemWhenAfterSaleSuccess(Long orderId, Long id, Integer refundPrice) {
        TradeOrderDO order = tradeOrderMapper.selectByIdForUpdate(orderId);
        if (order == null) {
            throw exception(ORDER_NOT_FOUND);
        }
        // 1.1 更新订单项
        updateOrderItemAfterSaleStatus(id, TradeOrderItemAfterSaleStatusEnum.APPLY.getStatus(),
                TradeOrderItemAfterSaleStatusEnum.SUCCESS.getStatus(), null);
        List<TradeOrderItemDO> orderItems = tradeOrderItemMapper.selectListByOrderIdForUpdate(orderId);
        TradeOrderItemDO orderItem = orderItems.stream().filter(item -> id.equals(item.getId())).findFirst()
                .orElseThrow(() -> exception(ORDER_ITEM_NOT_FOUND));
        syncSubOrderAfterSaleStatus(orderItem, orderItems);
        tradeOrderHandlers.forEach(handler -> handler.afterCancelOrderItem(order, orderItem));

        Integer orderRefundPrice = ObjectUtil.defaultIfNull(order.getRefundPrice(), 0) + refundPrice;
        Integer orderRefundPoint = ObjectUtil.defaultIfNull(order.getRefundPoint(), 0)
                + ObjectUtil.defaultIfNull(orderItem.getUsePoint(), 0);
        boolean allSuccess = !orderItems.isEmpty() && orderItems.stream().allMatch(item ->
                TradeOrderItemAfterSaleStatusEnum.SUCCESS.getStatus().equals(item.getAfterSaleStatus()));
        Integer refundStatus = allSuccess ?
                TradeOrderRefundStatusEnum.ALL.getStatus() // 如果都售后成功，则需要取消订单
                : TradeOrderRefundStatusEnum.PART.getStatus();
        tradeOrderMapper.updateById(new TradeOrderDO().setId(order.getId())
                .setRefundStatus(refundStatus)
                .setRefundPrice(orderRefundPrice).setRefundPoint(orderRefundPoint));
        // 2.2 如果全部退款，则进行取消订单
        if (allSuccess) {
            getSelf().cancelOrderByAfterSale(order, orderItems);
        } else if (orderItem.getSubOrderId() != null && TradeOrderStatusEnum.isUndelivered(order.getStatus())) {
            List<TradeOrderSubDO> subs = tradeOrderSubMapper.selectListByOrderIdForUpdate(orderId);
            if (!subs.isEmpty() && subs.stream().allMatch(sub -> TradeOrderStatusEnum.haveDelivered(sub.getStatus())
                    || TradeOrderStatusEnum.isCanceled(sub.getStatus()))) {
                TradeOrderSubDO lastDelivery = subs.stream()
                        .filter(sub -> TradeOrderStatusEnum.haveDelivered(sub.getStatus()) && sub.getDeliveryTime() != null)
                        .max(Comparator.comparing(TradeOrderSubDO::getDeliveryTime)).orElse(null);
                if (lastDelivery != null) {
                    int changed = tradeOrderMapper.updateByIdAndStatus(orderId, order.getStatus(), new TradeOrderDO()
                            .setStatus(TradeOrderStatusEnum.DELIVERED.getStatus()).setDeliveryTime(lastDelivery.getDeliveryTime()));
                    if (changed > 0) {
                        order.setStatus(TradeOrderStatusEnum.DELIVERED.getStatus()).setDeliveryTime(lastDelivery.getDeliveryTime())
                                .setLogisticsId(lastDelivery.getLogisticsId()).setLogisticsNo(lastDelivery.getLogisticsNo());
                        notifyOrderDelivered(order);
                    }
                }
            }
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateOrderItemWhenAfterSaleExchangeSuccess(Long orderId, Long id) {
        TradeOrderDO order = tradeOrderMapper.selectByIdForUpdate(orderId);
        if (order == null) {
            throw exception(ORDER_NOT_FOUND);
        }
        updateOrderItemAfterSaleStatus(id, TradeOrderItemAfterSaleStatusEnum.APPLY.getStatus(),
                TradeOrderItemAfterSaleStatusEnum.EXCHANGED.getStatus(), null);
        TradeOrderItemDO orderItem = tradeOrderItemMapper.selectById(id);
        if (orderItem == null || !orderId.equals(orderItem.getOrderId()) || orderItem.getSubOrderId() == null) {
            return;
        }
        List<TradeOrderItemDO> subItems = tradeOrderItemMapper.selectListByOrderIdForUpdate(orderId).stream()
                .filter(item -> orderItem.getSubOrderId().equals(item.getSubOrderId())).toList();
        boolean applying = subItems.stream().anyMatch(item ->
                TradeOrderItemAfterSaleStatusEnum.APPLY.getStatus().equals(item.getAfterSaleStatus()));
        boolean allExchanged = !subItems.isEmpty() && subItems.stream().allMatch(item ->
                TradeOrderItemAfterSaleStatusEnum.EXCHANGED.getStatus().equals(item.getAfterSaleStatus()));
        boolean allRefunded = !subItems.isEmpty() && subItems.stream().allMatch(item ->
                TradeOrderItemAfterSaleStatusEnum.SUCCESS.getStatus().equals(item.getAfterSaleStatus()));
        tradeOrderSubMapper.updateById(new TradeOrderSubDO().setId(orderItem.getSubOrderId())
                .setAfterSaleStatus(applying ? TradeOrderItemAfterSaleStatusEnum.APPLY.getStatus()
                        : allExchanged ? TradeOrderItemAfterSaleStatusEnum.EXCHANGED.getStatus()
                        : allRefunded ? TradeOrderItemAfterSaleStatusEnum.SUCCESS.getStatus()
                        : TradeOrderItemAfterSaleStatusEnum.NONE.getStatus()));
    }

    @Override
    public void updateOrderItemWhenAfterSaleCancel(Long orderId, Long id) {
        tradeOrderMapper.selectByIdForUpdate(orderId);
        // 更新订单项
        updateOrderItemAfterSaleStatus(id, TradeOrderItemAfterSaleStatusEnum.APPLY.getStatus(),
                TradeOrderItemAfterSaleStatusEnum.NONE.getStatus(), null);
        List<TradeOrderItemDO> items = tradeOrderItemMapper.selectListByOrderIdForUpdate(orderId);
        items.stream().filter(item -> id.equals(item.getId())).findFirst()
                .ifPresent(item -> syncSubOrderAfterSaleStatus(item, items));
    }

    private void syncSubOrderAfterSaleStatus(TradeOrderItemDO orderItem, List<TradeOrderItemDO> orderItems) {
        if (orderItem == null || orderItem.getSubOrderId() == null) {
            return;
        }
        List<TradeOrderItemDO> subItems = orderItems.stream()
                .filter(item -> orderItem.getSubOrderId().equals(item.getSubOrderId())).toList();
        boolean allSuccess = !subItems.isEmpty() && subItems.stream().allMatch(item ->
                Objects.equals(item.getAfterSaleStatus(), TradeOrderItemAfterSaleStatusEnum.SUCCESS.getStatus()));
        boolean applying = subItems.stream().anyMatch(item ->
                TradeOrderItemAfterSaleStatusEnum.APPLY.getStatus().equals(item.getAfterSaleStatus()));
        boolean refunded = subItems.stream().anyMatch(item ->
                TradeOrderItemAfterSaleStatusEnum.SUCCESS.getStatus().equals(item.getAfterSaleStatus()));
        tradeOrderSubMapper.updateById(new TradeOrderSubDO().setId(orderItem.getSubOrderId())
                .setStatus(allSuccess ? TradeOrderStatusEnum.CANCELED.getStatus() : null)
                .setAfterSaleStatus(allSuccess ? TradeOrderItemAfterSaleStatusEnum.SUCCESS.getStatus()
                        : (applying ? TradeOrderItemAfterSaleStatusEnum.APPLY.getStatus()
                        : TradeOrderItemAfterSaleStatusEnum.NONE.getStatus()))
                .setRefundStatus(allSuccess ? TradeOrderRefundStatusEnum.ALL.getStatus()
                        : (refunded ? TradeOrderRefundStatusEnum.PART.getStatus()
                        : TradeOrderRefundStatusEnum.NONE.getStatus())));
    }

    private void updateOrderItemAfterSaleStatus(Long id, Integer oldAfterSaleStatus, Integer newAfterSaleStatus,
                                                Long afterSaleId) {
        // 更新订单项
        int updateCount = tradeOrderItemMapper.updateAfterSaleStatus(id, oldAfterSaleStatus, newAfterSaleStatus, afterSaleId);
        if (updateCount <= 0) {
            throw exception(ORDER_ITEM_UPDATE_AFTER_SALE_STATUS_FAIL);
        }

    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    @TradeOrderLog(operateType = TradeOrderOperateTypeEnum.MEMBER_COMMENT)
    public Long createOrderItemCommentByMember(Long userId, AppTradeOrderItemCommentCreateReqVO createReqVO) {
        // 1.1 先通过订单项 ID，查询订单项是否存在
        TradeOrderItemDO orderItem = tradeOrderItemMapper.selectByIdAndUserId(createReqVO.getOrderItemId(), userId);
        if (orderItem == null) {
            throw exception(ORDER_ITEM_NOT_FOUND);
        }
        // 1.2 校验订单相关状态
        // 与售后流程按同一顺序锁定主订单和订单项，读取最新状态。
        TradeOrderDO order = tradeOrderMapper.selectByIdForUpdate(orderItem.getOrderId());
        if (order == null || !Objects.equals(order.getUserId(), userId)) {
            throw exception(ORDER_NOT_FOUND);
        }
        if (ObjectUtil.notEqual(order.getStatus(), TradeOrderStatusEnum.COMPLETED.getStatus())) {
            throw exception(ORDER_COMMENT_FAIL_STATUS_NOT_COMPLETED);
        }
        if (ObjectUtil.notEqual(order.getCommentStatus(), Boolean.FALSE)) {
            throw exception(ORDER_COMMENT_STATUS_NOT_FALSE);
        }
        List<TradeOrderItemDO> orderItems = tradeOrderItemMapper.selectListByOrderIdForUpdate(order.getId());
        orderItem = orderItems.stream().filter(item -> Objects.equals(item.getId(), createReqVO.getOrderItemId()))
                .findFirst().orElseThrow(() -> exception(ORDER_ITEM_NOT_FOUND));
        if (!isOrderItemOutsideAfterSale(orderItem)) {
            throw exception(ORDER_COMMENT_FAIL_ITEM_AFTER_SALE);
        }
        if (Boolean.TRUE.equals(orderItem.getCommentStatus())) {
            throw exception(ORDER_COMMENT_STATUS_NOT_FALSE);
        }

        // 2. 创建评价
        Long commentId = createOrderItemComment0(orderItem, createReqVO);

        // 3. 检查整单是否可以标记为评价完成
        finishOrderCommentIfReady(order, orderItems);
        return commentId;
    }

    @Override
    public int createOrderItemCommentBySystem() {
        // 1. 查询过期的待支付订单
        LocalDateTime expireTime = minusTime(tradeOrderProperties.getCommentExpireTime());
        List<TradeOrderDO> orders = tradeOrderMapper.selectListByStatusAndReceiveTimeLt(
                TradeOrderStatusEnum.COMPLETED.getStatus(), expireTime, false);
        if (CollUtil.isEmpty(orders)) {
            return 0;
        }

        // 2. 遍历执行，逐个取消
        int count = 0;
        for (TradeOrderDO order : orders) {
            try {
                getSelf().createOrderItemCommentBySystemBySystem(order);
                count++;
            } catch (Throwable e) {
                log.error("[createOrderItemCommentBySystem][order({}) 过期订单异常]", order.getId(), e);
            }
        }
        return count;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateOrderCombinationInfo(Long orderId, Long activityId, Long combinationRecordId, Long headId) {
        tradeOrderMapper.updateById(
                new TradeOrderDO().setId(orderId).setCombinationActivityId(activityId)
                        .setCombinationRecordId(combinationRecordId).setCombinationHeadId(headId));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void cancelPaidOrder(Long userId, Long orderId, Integer cancelType) {
        // 1.1 这里校验下 cancelType 只允许拼团关闭；
        if (ObjUtil.notEqual(TradeOrderCancelTypeEnum.COMBINATION_CLOSE.getType(), cancelType)) {
            return;
        }
        // 1.2 检验订单存在
        TradeOrderDO order = tradeOrderMapper.selectOrderByIdAndUserId(orderId, userId);
        if (order == null) {
            throw exception(ORDER_NOT_FOUND);
        }
        // 1.3 校验订单是否支付
        if (!order.getPayStatus()) {
            throw exception(ORDER_CANCEL_PAID_FAIL, "已支付");
        }
        // 1.4 校验订单是否未退款
        if (ObjUtil.notEqual(TradeOrderRefundStatusEnum.NONE.getStatus(), order.getRefundStatus())) {
            throw exception(ORDER_CANCEL_PAID_FAIL, "未退款");
        }

        cancelOrderWithRefund(order, TradeOrderCancelTypeEnum.COMBINATION_CLOSE,
                TradeOrderCancelTypeEnum.COMBINATION_CLOSE.getName(), NetUtil.getLocalhostStr());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updatePaidOrderRefunded(Long id, Long payRefundId) {
        PayRefundRespDTO payRefund = payRefundApi.getRefund(payRefundId).getCheckedData();
        if (payRefund == null) {
            throw exception(ORDER_UPDATE_PAID_ORDER_REFUNDED_FAIL_REFUND_NOT_FOUND);
        }
        // 特殊：因为在 cancelPaidOrder 已经进行订单的取消，所以这里必须退款成功！！！
        if (!PayRefundStatusEnum.isSuccess(payRefund.getStatus())) {
            throw exception(ORDER_UPDATE_PAID_ORDER_REFUNDED_FAIL_REFUND_STATUS_NOT_SUCCESS);
        }
        TradeOrderDO order = tradeOrderMapper.selectByIdForUpdate(id);
        if (order == null || !String.valueOf(id).equals(payRefund.getMerchantOrderId())) {
            throw exception(ORDER_NOT_FOUND);
        }
        int currentRefundPrice = order.getRefundPrice() == null ? 0 : order.getRefundPrice();
        int targetRefundPrice = resolveTargetRefundPrice(payRefund.getMerchantRefundId(), order.getPayPrice());
        if (targetRefundPrice <= 0) {
            return;
        }
        if (targetRefundPrice > order.getPayPrice()) {
            throw exception(ORDER_REFUND_FAIL_AMOUNT_EXCEEDS_REMAINING);
        }
        // 每张部分退款单独入账，即使累计退款金额已经被后到先处理的通知更新。
        if (payRefund.getMerchantRefundId().startsWith("order-" + id + "-partial-")) {
            memberLevelApi.reduceExperience(order.getUserId(), payRefund.getRefundPrice(),
                    MemberExperienceBizTypeEnum.ORDER_GIVE_CANCEL_PARTIAL.getType(), String.valueOf(payRefundId)).checkError();
        }
        if (currentRefundPrice >= targetRefundPrice) {
            return;
        }
        tradeOrderMapper.updateById(new TradeOrderDO().setId(id)
                .setRefundPrice(targetRefundPrice)
                .setRefundStatus(targetRefundPrice == order.getPayPrice()
                        ? TradeOrderRefundStatusEnum.ALL.getStatus() : TradeOrderRefundStatusEnum.PART.getStatus()));
    }

    private int resolveTargetRefundPrice(String merchantRefundId, int orderPayPrice) {
        if (StrUtil.isBlank(merchantRefundId) || !merchantRefundId.startsWith("order-")) {
            return 0;
        }
        String suffix = merchantRefundId.substring("order-".length());
        int partialMarker = suffix.indexOf("-partial-");
        String target = partialMarker >= 0 ? suffix.substring(partialMarker + "-partial-".length()) : null;
        if (target == null || target.isEmpty()) {
            return orderPayPrice;
        }
        try {
            return Integer.parseInt(target);
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    @Override
    public void updateOrderGiveCouponIds(Long userId, Long orderId, List<Long> giveCouponIds) {
        // 1. 检验订单存在
        TradeOrderDO order = tradeOrderMapper.selectOrderByIdAndUserId(orderId, userId);
        if (order == null) {
            throw exception(ORDER_NOT_FOUND);
        }

        // 2. 更新订单赠送的优惠券编号列表
        tradeOrderMapper.updateById(new TradeOrderDO().setId(orderId).setGiveCouponIds(giveCouponIds));
    }

    /**
     * 创建单个订单的评论
     *
     * @param order 订单
     */
    @Transactional(rollbackFor = Exception.class)
    @TradeOrderLog(operateType = TradeOrderOperateTypeEnum.SYSTEM_COMMENT)
    public void createOrderItemCommentBySystemBySystem(TradeOrderDO order) {
        // 1. 锁定订单并重新检查状态，避免和手动评价或售后处理冲突
        order = tradeOrderMapper.selectByIdForUpdate(order.getId());
        if (order == null || !TradeOrderStatusEnum.isCompleted(order.getStatus())
                || !Boolean.FALSE.equals(order.getCommentStatus())) {
            return;
        }
        List<TradeOrderItemDO> orderItems = tradeOrderItemMapper.selectListByOrderIdForUpdate(order.getId());

        // 2. 逐个评论
        for (TradeOrderItemDO orderItem : orderItems) {
            if (!isOrderItemOutsideAfterSale(orderItem) || Boolean.TRUE.equals(orderItem.getCommentStatus())) {
                continue;
            }
            AppTradeOrderItemCommentCreateReqVO commentCreateReqVO = new AppTradeOrderItemCommentCreateReqVO()
                    .setOrderItemId(orderItem.getId()).setAnonymous(false).setContent("")
                    .setBenefitScores(5).setDescriptionScores(5);
            createOrderItemComment0(orderItem, commentCreateReqVO);
        }

        finishOrderCommentIfReady(order, orderItems);
    }

    private boolean isOrderItemOutsideAfterSale(TradeOrderItemDO item) {
        return item.getAfterSaleStatus() == null || TradeOrderItemAfterSaleStatusEnum.isNone(item.getAfterSaleStatus());
    }

    private void finishOrderCommentIfReady(TradeOrderDO order, List<TradeOrderItemDO> orderItems) {
        // 售后中的商品在售后关闭后仍可评价，只有已退款的商品不参与完成判定。
        if (orderItems.isEmpty() || orderItems.stream().anyMatch(item -> !Boolean.TRUE.equals(item.getCommentStatus())
                && !Objects.equals(item.getAfterSaleStatus(), TradeOrderItemAfterSaleStatusEnum.SUCCESS.getStatus()))) {
            return;
        }
        tradeOrderMapper.updateById(new TradeOrderDO().setId(order.getId()).setCommentStatus(Boolean.TRUE)
                .setFinishTime(LocalDateTime.now()));
        TradeOrderLogUtils.setOrderInfo(order.getId(), order.getStatus(), order.getStatus());
    }

    /**
     * 创建订单项的评论的核心实现
     *
     * @param orderItem   订单项
     * @param createReqVO 评论内容
     * @return 评论编号
     */
    private Long createOrderItemComment0(TradeOrderItemDO orderItem, AppTradeOrderItemCommentCreateReqVO createReqVO) {
        // 1. 创建评价
        ProductCommentCreateReqDTO productCommentCreateReqDTO = TradeOrderConvert.INSTANCE.convert04(createReqVO, orderItem);
        Long commentId = productCommentApi.createComment(productCommentCreateReqDTO).getCheckedData();

        // 2. 更新订单项评价状态
        tradeOrderItemMapper.updateById(new TradeOrderItemDO().setId(orderItem.getId()).setCommentStatus(Boolean.TRUE));
        orderItem.setCommentStatus(Boolean.TRUE);
        return commentId;
    }

    // =================== 营销相关的操作 ===================

    /**
     * 获得自身的代理对象，解决 AOP 生效问题
     *
     * @return 自己
     */
    private TradeOrderUpdateServiceImpl getSelf() {
        return SpringUtil.getBean(getClass());
    }

}
