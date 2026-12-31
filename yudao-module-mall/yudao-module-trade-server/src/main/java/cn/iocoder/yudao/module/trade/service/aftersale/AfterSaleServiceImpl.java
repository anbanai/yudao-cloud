package cn.iocoder.yudao.module.trade.service.aftersale;

import cn.hutool.core.map.MapUtil;
import cn.hutool.core.util.ObjUtil;
import cn.hutool.core.util.ObjectUtil;
import cn.hutool.core.util.StrUtil;
import cn.iocoder.yudao.framework.common.enums.UserTypeEnum;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.framework.common.util.object.ObjectUtils;
import cn.iocoder.yudao.module.pay.api.refund.PayRefundApi;
import cn.iocoder.yudao.module.pay.api.refund.dto.PayRefundCreateReqDTO;
import cn.iocoder.yudao.module.pay.api.refund.dto.PayRefundFundAllocationDTO;
import cn.iocoder.yudao.module.pay.api.refund.dto.PayRefundRespDTO;
import cn.iocoder.yudao.module.pay.enums.refund.PayRefundStatusEnum;
import cn.iocoder.yudao.module.promotion.api.combination.CombinationRecordApi;
import cn.iocoder.yudao.module.promotion.api.combination.dto.CombinationRecordRespDTO;
import cn.iocoder.yudao.module.promotion.enums.combination.CombinationRecordStatusEnum;
import cn.iocoder.yudao.module.trade.controller.admin.aftersale.vo.AfterSaleDisagreeReqVO;
import cn.iocoder.yudao.module.trade.controller.admin.aftersale.vo.AfterSaleOrderShipmentRespVO;
import cn.iocoder.yudao.module.trade.controller.admin.aftersale.vo.AfterSalePageReqVO;
import cn.iocoder.yudao.module.trade.controller.admin.aftersale.vo.AfterSaleRefuseReqVO;
import cn.iocoder.yudao.module.trade.controller.app.aftersale.vo.AppAfterSaleCreateReqVO;
import cn.iocoder.yudao.module.trade.controller.app.aftersale.vo.AppAfterSaleDeliveryReqVO;
import cn.iocoder.yudao.module.trade.controller.app.aftersale.vo.AppAfterSalePageReqVO;
import cn.iocoder.yudao.module.trade.convert.aftersale.AfterSaleConvert;
import cn.iocoder.yudao.module.trade.dal.dataobject.aftersale.AfterSaleDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.config.TradeConfigDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.delivery.DeliveryExpressDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderLogDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderItemDO;
import cn.iocoder.yudao.module.trade.dal.mysql.aftersale.AfterSaleMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.aftersale.AfterSaleReturnShipmentMapper;
import cn.iocoder.yudao.module.trade.dal.redis.no.TradeNoRedisDAO;
import cn.iocoder.yudao.module.trade.enums.aftersale.AfterSaleOperateTypeEnum;
import cn.iocoder.yudao.module.trade.enums.aftersale.AfterSaleStatusEnum;
import cn.iocoder.yudao.module.trade.enums.aftersale.AfterSaleTypeEnum;
import cn.iocoder.yudao.module.trade.enums.aftersale.AfterSaleWayEnum;
import cn.iocoder.yudao.module.trade.enums.aftersale.ReturnShipmentStatusEnum;
import cn.iocoder.yudao.module.trade.enums.order.TradeOrderItemAfterSaleStatusEnum;
import cn.iocoder.yudao.module.trade.enums.order.TradeOrderStatusEnum;
import cn.iocoder.yudao.module.trade.enums.order.TradeOrderTypeEnum;
import cn.iocoder.yudao.module.trade.framework.aftersale.core.annotations.AfterSaleLog;
import cn.iocoder.yudao.module.trade.framework.aftersale.core.utils.AfterSaleLogUtils;
import cn.iocoder.yudao.module.trade.framework.order.config.TradeOrderProperties;
import cn.iocoder.yudao.module.trade.service.aftersale.bo.AfterSaleLogCreateReqBO;
import cn.iocoder.yudao.module.trade.service.config.TradeConfigService;
import cn.iocoder.yudao.module.trade.service.delivery.DeliveryExpressService;
import cn.iocoder.yudao.module.trade.service.order.TradeOrderQueryService;
import cn.iocoder.yudao.module.trade.service.order.TradeOrderUpdateService;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.validation.annotation.Validated;

import java.time.LocalDateTime;
import java.util.List;

import static cn.iocoder.yudao.framework.common.util.date.LocalDateTimeUtils.minusTime;

import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.framework.common.util.json.JsonUtils.toJsonString;
import static cn.iocoder.yudao.module.trade.enums.ErrorCodeConstants.*;

/**
 * 售后订单 Service 实现类
 *
 * @author 芋道源码
 */
@Slf4j
@Service
@Validated
public class AfterSaleServiceImpl implements AfterSaleService {

    @Resource
    @Lazy // 延迟加载，避免循环依赖
    private TradeOrderUpdateService tradeOrderUpdateService;
    @Resource
    private TradeOrderQueryService tradeOrderQueryService;
    @Resource
    private DeliveryExpressService deliveryExpressService;

    @Resource
    private TradeConfigService tradeConfigService;
    @Resource
    private AfterSaleLogService afterSaleLogService;
    @Resource
    private AfterSaleMapper tradeAfterSaleMapper;
    @Resource
    private AfterSaleReturnShipmentMapper returnShipmentMapper;
    @Resource
    private AfterSaleReturnShipmentService returnShipmentService;
    @Resource
    private PlatformTransactionManager transactionManager;
    @Resource
    private TradeNoRedisDAO tradeNoRedisDAO;

    @Resource
    private PayRefundApi payRefundApi;
    @Resource
    private CombinationRecordApi combinationRecordApi;

    @Resource
    private TradeOrderProperties tradeOrderProperties;

    @Override
    public PageResult<AfterSaleDO> getAfterSalePage(AfterSalePageReqVO pageReqVO) {
        return tradeAfterSaleMapper.selectPage(pageReqVO);
    }

    @Override
    public PageResult<AfterSaleDO> getAfterSalePageForMerchant(Long merchantId, AfterSalePageReqVO pageReqVO) {
        return tradeAfterSaleMapper.selectPageByMerchantId(pageReqVO, merchantId);
    }

    @Override
    public PageResult<AfterSaleDO> getAfterSalePage(Long userId, AppAfterSalePageReqVO pageReqVO) {
        return tradeAfterSaleMapper.selectPage(userId, pageReqVO);
    }

    @Override
    public AfterSaleDO getAfterSale(Long userId, Long id) {
        return tradeAfterSaleMapper.selectByIdAndUserId(id, userId);
    }

    @Override
    public AfterSaleDO getAfterSale(Long id) {
        return tradeAfterSaleMapper.selectById(id);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    @AfterSaleLog(operateType = AfterSaleOperateTypeEnum.MEMBER_CREATE)
    public Long createAfterSale(Long userId, AppAfterSaleCreateReqVO createReqVO) {
        // 第一步，前置校验
        TradeOrderItemDO tradeOrderItem = validateOrderItemApplicable(userId, createReqVO);

        // 第二步，存储售后订单
        AfterSaleDO afterSale = createAfterSale(createReqVO, tradeOrderItem);
        autoRefundIfEligible(userId, tradeOrderItem, afterSale);
        return afterSale.getId();
    }

    /**
     * 校验交易订单项是否可以申请售后
     *
     * @param userId      用户编号
     * @param createReqVO 售后创建信息
     * @return 交易订单项
     */
    private TradeOrderItemDO validateOrderItemApplicable(Long userId, AppAfterSaleCreateReqVO createReqVO) {
        // 校验订单项存在
        TradeOrderItemDO orderItem = tradeOrderQueryService.getOrderItem(userId, createReqVO.getOrderItemId());
        if (orderItem == null) {
            throw exception(ORDER_ITEM_NOT_FOUND);
        }
        // 已申请售后，不允许再发起售后申请
        if (!TradeOrderItemAfterSaleStatusEnum.isNone(orderItem.getAfterSaleStatus())) {
            throw exception(AFTER_SALE_CREATE_FAIL_ORDER_ITEM_APPLIED);
        }
        boolean exchange = AfterSaleWayEnum.EXCHANGE.getWay().equals(createReqVO.getWay());
        // 退款售后金额对应订单行实付，换货无退款或补款。
        int payPrice = orderItem.getPayPrice();
        int refundPrice = createReqVO.getRefundPrice();
        if (refundPrice < 0 || (exchange ? refundPrice != 0 : refundPrice != payPrice)) {
            throw exception(AFTER_SALE_CREATE_FAIL_REFUND_PRICE_ERROR);
        }

        // 校验订单存在
        TradeOrderDO order = tradeOrderQueryService.getOrder(userId, orderItem.getOrderId());
        if (order == null) {
            throw exception(ORDER_NOT_FOUND);
        }
        if (AfterSalePeriod.isExpired(order, LocalDateTime.now())) {
            throw exception(AFTER_SALE_CREATE_FAIL_EXPIRED);
        }
        // 已取消，无法发起售后
        if (TradeOrderStatusEnum.isCanceled(order.getStatus())) {
            throw exception(AFTER_SALE_CREATE_FAIL_ORDER_STATUS_CANCELED);
        }
        // 未支付，无法发起售后
        if (!TradeOrderStatusEnum.havePaid(order.getStatus())) {
            throw exception(AFTER_SALE_CREATE_FAIL_ORDER_STATUS_NO_PAID);
        }
        // 退货退款需已发货，换货还要求原商品已经签收。
        Integer fulfillmentStatus = orderItem.getSubOrderId() == null ? order.getStatus() : orderItem.getSubOrderStatus();
        if (AfterSaleWayEnum.RETURN_AND_REFUND.getWay().equals(createReqVO.getWay())
                && !TradeOrderStatusEnum.haveDelivered(fulfillmentStatus)) {
            throw exception(AFTER_SALE_CREATE_FAIL_ORDER_STATUS_NO_DELIVERED);
        }
        if (exchange) {
            if (!TradeOrderStatusEnum.haveDelivered(fulfillmentStatus)) {
                throw exception(AFTER_SALE_CREATE_FAIL_ORDER_STATUS_NO_DELIVERED);
            }
            var shipment = tradeOrderQueryService.getAfterSaleOrderShipment(order, orderItem, true);
            if (shipment == null || (shipment.getReceiveTime() == null
                    && !AfterSaleOrderShipmentRespVO.TRACK_SIGNED.equals(shipment.getTrackStatus()))) {
                throw exception(AFTER_SALE_CREATE_FAIL_ORDER_ITEM_NOT_RECEIVED);
            }
        }
        // 如果是拼团订单，则进行中不允许售后
        if (TradeOrderTypeEnum.isCombination(order.getType())) {
            CombinationRecordRespDTO combinationRecord = combinationRecordApi.getCombinationRecordByOrderId(
                    order.getUserId(), order.getId()).getCheckedData();
            if (combinationRecord != null && CombinationRecordStatusEnum.isInProgress(combinationRecord.getStatus())) {
                throw exception(AFTER_SALE_CREATE_FAIL_ORDER_STATUS_COMBINATION_IN_PROGRESS);
            }
        }
        return orderItem;
    }

    private AfterSaleDO createAfterSale(AppAfterSaleCreateReqVO createReqVO,
                                        TradeOrderItemDO orderItem) {
        // 创建售后单
        AfterSaleDO afterSale = AfterSaleConvert.INSTANCE.convert(createReqVO, orderItem);
        afterSale.setNo(tradeNoRedisDAO.generate(TradeNoRedisDAO.AFTER_SALE_NO_PREFIX));
        afterSale.setStatus(AfterSaleStatusEnum.APPLY.getStatus());
        // 标记是售中还是售后
        TradeOrderDO order = tradeOrderQueryService.getOrder(orderItem.getUserId(), orderItem.getOrderId());
        afterSale.setOrderNo(order.getNo()); // 记录 orderNo 订单流水，方便后续检索
        afterSale.setType(TradeOrderStatusEnum.isCompleted(order.getStatus())
                ? AfterSaleTypeEnum.AFTER_SALE.getType() : AfterSaleTypeEnum.IN_SALE.getType());
        tradeAfterSaleMapper.insert(afterSale);

        // 更新交易订单项的售后状态
        tradeOrderUpdateService.updateOrderItemWhenAfterSaleCreate(orderItem.getOrderId(), orderItem.getId(), afterSale.getId());

        // 记录售后日志
        if (AfterSaleWayEnum.EXCHANGE.getWay().equals(afterSale.getWay())) {
            AfterSaleLogUtils.setAfterSaleOperateType(AfterSaleOperateTypeEnum.MEMBER_EXCHANGE_CREATE);
        }
        AfterSaleLogUtils.setAfterSaleInfo(afterSale.getId(), null,
                AfterSaleStatusEnum.APPLY.getStatus());
        return afterSale;
    }

    private void autoRefundIfEligible(Long userId, TradeOrderItemDO orderItem, AfterSaleDO afterSale) {
        TradeConfigDO config = tradeConfigService.getTradeConfig();
        if (config == null || !Boolean.TRUE.equals(config.getAfterSaleFastRefundEnabled())
                || !AfterSaleWayEnum.REFUND.getWay().equals(afterSale.getWay())) {
            return;
        }
        TradeOrderDO order = tradeOrderQueryService.getOrder(orderItem.getUserId(), orderItem.getOrderId());
        Integer fulfillmentStatus = orderItem.getSubOrderId() == null ? order.getStatus() : orderItem.getSubOrderStatus();
        if (!TradeOrderStatusEnum.isUndelivered(fulfillmentStatus)) {
            return;
        }

        Integer approvedStatus = approveAfterSale(afterSale, 0L, null);
        createSystemAfterSaleLog(afterSale, AfterSaleStatusEnum.APPLY.getStatus(), approvedStatus,
                AfterSaleOperateTypeEnum.SYSTEM_AUTO_AGREE_APPLY);
        Integer refundedStatus = refundAfterSaleInternal(order.getUserIp(), afterSale.getId());
        createSystemAfterSaleLog(afterSale, approvedStatus, refundedStatus,
                AfterSaleOperateTypeEnum.SYSTEM_AUTO_REFUND);
    }

    private void createSystemAfterSaleLog(AfterSaleDO afterSale, Integer beforeStatus, Integer afterStatus,
                                          AfterSaleOperateTypeEnum operateType) {
        afterSaleLogService.createAfterSaleLog(new AfterSaleLogCreateReqBO()
                .setUserId(TradeOrderLogDO.USER_ID_SYSTEM).setUserType(TradeOrderLogDO.USER_TYPE_SYSTEM)
                .setAfterSaleId(afterSale.getId())
                .setBeforeStatus(beforeStatus).setAfterStatus(afterStatus)
                .setOperateType(operateType.getType()).setContent(operateType.getContent()));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    @AfterSaleLog(operateType = AfterSaleOperateTypeEnum.ADMIN_AGREE_APPLY)
    public void agreeAfterSale(Long userId, Long id) {
        agreeAfterSaleInternal(userId, id, null);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    @AfterSaleLog(operateType = AfterSaleOperateTypeEnum.ADMIN_AGREE_APPLY)
    public void agreeAfterSale(Long userId, Long id, Long merchantId) {
        agreeAfterSaleInternal(userId, id, merchantId);
    }

    private void agreeAfterSaleInternal(Long userId, Long id, Long merchantId) {
        // 校验售后单存在，并状态未审批
        AfterSaleDO afterSale = validateAfterSaleAuditable(id, merchantId);

        Integer newStatus = approveAfterSale(afterSale, userId, merchantId);
        // 记录售后日志
        if (AfterSaleWayEnum.EXCHANGE.getWay().equals(afterSale.getWay())) {
            AfterSaleLogUtils.setAfterSaleOperateType(AfterSaleOperateTypeEnum.ADMIN_AGREE_EXCHANGE_APPLY);
        }
        AfterSaleLogUtils.setAfterSaleInfo(afterSale.getId(), afterSale.getStatus(), newStatus);
    }

    private Integer approveAfterSale(AfterSaleDO afterSale, Long userId, Long merchantId) {
        // 退款申请进入 WAIT_REFUND；退货退款等待买家退货。
        Integer newStatus = AfterSaleWayEnum.REFUND.getWay().equals(afterSale.getWay())
                ? AfterSaleStatusEnum.WAIT_REFUND.getStatus() : AfterSaleStatusEnum.SELLER_AGREE.getStatus();
        updateAfterSaleStatus(afterSale.getId(), AfterSaleStatusEnum.APPLY.getStatus(), merchantId, new AfterSaleDO()
                .setStatus(newStatus).setAuditUserId(userId).setAuditTime(LocalDateTime.now()));
        return newStatus;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    @AfterSaleLog(operateType = AfterSaleOperateTypeEnum.ADMIN_DISAGREE_APPLY)
    public void disagreeAfterSale(Long userId, AfterSaleDisagreeReqVO auditReqVO) {
        disagreeAfterSaleInternal(userId, auditReqVO, null);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    @AfterSaleLog(operateType = AfterSaleOperateTypeEnum.ADMIN_DISAGREE_APPLY)
    public void disagreeAfterSale(Long userId, AfterSaleDisagreeReqVO auditReqVO, Long merchantId) {
        disagreeAfterSaleInternal(userId, auditReqVO, merchantId);
    }

    private void disagreeAfterSaleInternal(Long userId, AfterSaleDisagreeReqVO auditReqVO, Long merchantId) {
        // 校验售后单存在，并状态未审批
        AfterSaleDO afterSale = validateAfterSaleAuditable(auditReqVO.getId(), merchantId);

        // 更新售后单的状态
        Integer newStatus = AfterSaleStatusEnum.SELLER_DISAGREE.getStatus();
        updateAfterSaleStatus(afterSale.getId(), AfterSaleStatusEnum.APPLY.getStatus(), merchantId, new AfterSaleDO()
                .setStatus(newStatus).setAuditUserId(userId).setAuditTime(LocalDateTime.now())
                .setAuditReason(auditReqVO.getAuditReason()));

        // 记录售后日志
        if (AfterSaleWayEnum.EXCHANGE.getWay().equals(afterSale.getWay())) {
            AfterSaleLogUtils.setAfterSaleOperateType(AfterSaleOperateTypeEnum.ADMIN_DISAGREE_EXCHANGE_APPLY);
        }
        AfterSaleLogUtils.setAfterSaleInfo(afterSale.getId(), afterSale.getStatus(), newStatus);

        // 更新交易订单项的售后状态为【未申请】
        tradeOrderUpdateService.updateOrderItemWhenAfterSaleCancel(afterSale.getOrderId(), afterSale.getOrderItemId());
    }

    /**
     * 校验售后单是否可审批（同意售后、拒绝售后）
     *
     * @param id 售后编号
     * @return 售后单
     */
    private AfterSaleDO validateAfterSaleAuditable(Long id) {
        return validateAfterSaleAuditable(id, null);
    }

    private AfterSaleDO validateAfterSaleAuditable(Long id, Long merchantId) {
        AfterSaleDO afterSale = tradeAfterSaleMapper.selectById(id);
        if (afterSale == null) {
            throw exception(AFTER_SALE_NOT_FOUND);
        }
        if (ObjectUtil.notEqual(afterSale.getStatus(), AfterSaleStatusEnum.APPLY.getStatus())) {
            throw exception(AFTER_SALE_AUDIT_FAIL_STATUS_NOT_APPLY);
        }
        if (merchantId != null && tradeAfterSaleMapper.selectByIdAndMerchantId(id, merchantId) == null) {
            throw exception(AFTER_SALE_NOT_FOUND);
        }
        return afterSale;
    }

    private void updateAfterSaleStatus(Long id, Integer status, AfterSaleDO updateObj) {
        updateAfterSaleStatus(id, status, null, updateObj);
    }

    private void updateAfterSaleStatus(Long id, Integer status, Long merchantId, AfterSaleDO updateObj) {
        int updateCount = merchantId == null
                ? tradeAfterSaleMapper.updateByIdAndStatus(id, status, updateObj)
                : tradeAfterSaleMapper.updateByIdAndStatusAndMerchantId(id, status, merchantId, updateObj);
        if (updateCount == 0) {
            throw exception(AFTER_SALE_UPDATE_STATUS_FAIL);
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    @AfterSaleLog(operateType = AfterSaleOperateTypeEnum.MEMBER_DELIVERY)
    public void deliveryAfterSale(Long userId, AppAfterSaleDeliveryReqVO deliveryReqVO) {
        // 校验售后单存在，并状态未退货
        AfterSaleDO afterSale = tradeAfterSaleMapper.selectByIdForUpdate(deliveryReqVO.getId());
        if (afterSale == null || ObjectUtil.notEqual(afterSale.getUserId(), userId)) {
            throw exception(AFTER_SALE_NOT_FOUND);
        }
        if (ObjectUtil.notEqual(afterSale.getStatus(), AfterSaleStatusEnum.SELLER_AGREE.getStatus())) {
            throw exception(AFTER_SALE_DELIVERY_FAIL_STATUS_NOT_SELLER_AGREE);
        }
        if (ObjectUtil.equal(afterSale.getWay(), AfterSaleWayEnum.EXCHANGE.getWay())) {
            throw exception(AFTER_SALE_DELIVERY_FAIL_STATUS_NOT_SELLER_AGREE);
        }
        // Keep the legacy manual-delivery fallback mutually exclusive with an active
        // provider shipment. Once a provider order is creating, unknown, picked up,
        // or delivered, accepting another waybill would create two return flows.
        var returnShipment = returnShipmentMapper.selectByAfterSaleId(afterSale.getId());
        if (returnShipment != null) {
            returnShipment = returnShipmentMapper.selectByIdForUpdate(returnShipment.getId());
        }
        if (returnShipment != null && !ReturnShipmentStateMachine.canUseManualFallback(returnShipment.statusEnum())) {
            throw exception(RETURN_SHIPMENT_ALREADY_EXISTS);
        }
        DeliveryExpressDO express = deliveryExpressService.validateDeliveryExpress(deliveryReqVO.getLogisticsId());

        // 更新售后单的物流信息
        updateAfterSaleStatus(afterSale.getId(), AfterSaleStatusEnum.SELLER_AGREE.getStatus(), new AfterSaleDO()
                .setStatus(AfterSaleStatusEnum.BUYER_DELIVERY.getStatus())
                .setReturnDescription(deliveryReqVO.getReturnDescription()).setReturnMediaUrls(deliveryReqVO.getReturnMediaUrls())
                .setLogisticsId(deliveryReqVO.getLogisticsId()).setLogisticsNo(deliveryReqVO.getLogisticsNo())
                .setDeliveryTime(LocalDateTime.now()));

        // 记录售后日志
        AfterSaleLogUtils.setAfterSaleInfo(afterSale.getId(), afterSale.getStatus(),
                AfterSaleStatusEnum.BUYER_DELIVERY.getStatus(),
                MapUtil.<String, Object>builder().put("deliveryName", express.getName())
                        .put("logisticsNo", deliveryReqVO.getLogisticsNo()).build());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    @AfterSaleLog(operateType = AfterSaleOperateTypeEnum.ADMIN_AGREE_RECEIVE)
    public void receiveAfterSale(Long userId, Long id) {
        receiveAfterSaleInternal(userId, id, null);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    @AfterSaleLog(operateType = AfterSaleOperateTypeEnum.ADMIN_AGREE_RECEIVE)
    public void receiveAfterSale(Long userId, Long id, Long merchantId) {
        receiveAfterSaleInternal(userId, id, merchantId);
    }

    private void receiveAfterSaleInternal(Long userId, Long id, Long merchantId) {
        // 校验售后单存在，并状态为已退货
        AfterSaleDO afterSale = validateAfterSaleReceivable(id, merchantId);

        if (ObjectUtil.equal(afterSale.getWay(), AfterSaleWayEnum.EXCHANGE.getWay())) {
            updateAfterSaleStatus(afterSale.getId(), AfterSaleStatusEnum.BUYER_DELIVERY.getStatus(), merchantId,
                    new AfterSaleDO().setStatus(AfterSaleStatusEnum.WAIT_EXCHANGE_SHIPMENT.getStatus())
                            .setReceiveTime(LocalDateTime.now()));
            AfterSaleLogUtils.setAfterSaleOperateType(AfterSaleOperateTypeEnum.ADMIN_EXCHANGE_RECEIVE);
            AfterSaleLogUtils.setAfterSaleInfo(afterSale.getId(), afterSale.getStatus(),
                    AfterSaleStatusEnum.WAIT_EXCHANGE_SHIPMENT.getStatus());
            return;
        }
        // 更新售后单的状态
        updateAfterSaleStatus(afterSale.getId(), AfterSaleStatusEnum.BUYER_DELIVERY.getStatus(), merchantId, new AfterSaleDO()
                .setStatus(AfterSaleStatusEnum.WAIT_REFUND.getStatus()).setReceiveTime(LocalDateTime.now()));

        // 记录售后日志
        AfterSaleLogUtils.setAfterSaleInfo(afterSale.getId(), afterSale.getStatus(),
                AfterSaleStatusEnum.WAIT_REFUND.getStatus());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    @AfterSaleLog(operateType = AfterSaleOperateTypeEnum.ADMIN_DISAGREE_RECEIVE)
    public void refuseAfterSale(Long userId, AfterSaleRefuseReqVO refuseReqVO) {
        refuseAfterSaleInternal(userId, refuseReqVO, null);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    @AfterSaleLog(operateType = AfterSaleOperateTypeEnum.ADMIN_DISAGREE_RECEIVE)
    public void refuseAfterSale(Long userId, AfterSaleRefuseReqVO refuseReqVO, Long merchantId) {
        refuseAfterSaleInternal(userId, refuseReqVO, merchantId);
    }

    private void refuseAfterSaleInternal(Long userId, AfterSaleRefuseReqVO refuseReqVO, Long merchantId) {
        // 校验售后单存在，并状态为已退货
        AfterSaleDO afterSale = tradeAfterSaleMapper.selectById(refuseReqVO.getId());
        if (afterSale == null) {
            throw exception(AFTER_SALE_NOT_FOUND);
        }
        if (ObjectUtil.notEqual(afterSale.getStatus(), AfterSaleStatusEnum.BUYER_DELIVERY.getStatus())) {
            throw exception(AFTER_SALE_CONFIRM_FAIL_STATUS_NOT_BUYER_DELIVERY);
        }

        // 更新售后单的状态
        updateAfterSaleStatus(afterSale.getId(), AfterSaleStatusEnum.BUYER_DELIVERY.getStatus(), merchantId, new AfterSaleDO()
                .setStatus(AfterSaleStatusEnum.SELLER_REFUSE.getStatus()).setReceiveTime(LocalDateTime.now())
                .setReceiveReason(refuseReqVO.getRefuseMemo()));

        // 记录售后日志
        AfterSaleLogUtils.setAfterSaleInfo(afterSale.getId(), afterSale.getStatus(),
                AfterSaleStatusEnum.SELLER_REFUSE.getStatus(),
                MapUtil.of("reason", refuseReqVO.getRefuseMemo()));

        // 更新交易订单项的售后状态为【未申请】
        tradeOrderUpdateService.updateOrderItemWhenAfterSaleCancel(afterSale.getOrderId(), afterSale.getOrderItemId());
    }

    /**
     * 校验售后单是否可收货，即处于买家已发货
     *
     * @param id 售后编号
     * @return 售后单
     */
    private AfterSaleDO validateAfterSaleReceivable(Long id) {
        return validateAfterSaleReceivable(id, null);
    }

    private AfterSaleDO validateAfterSaleReceivable(Long id, Long merchantId) {
        AfterSaleDO afterSale = merchantId == null ? tradeAfterSaleMapper.selectById(id)
                : tradeAfterSaleMapper.selectByIdAndMerchantId(id, merchantId);
        if (afterSale == null) {
            throw exception(AFTER_SALE_NOT_FOUND);
        }
        if (ObjectUtil.notEqual(afterSale.getStatus(), AfterSaleStatusEnum.BUYER_DELIVERY.getStatus())) {
            throw exception(AFTER_SALE_CONFIRM_FAIL_STATUS_NOT_BUYER_DELIVERY);
        }
        if (ObjectUtils.equalsAny(afterSale.getWay(), AfterSaleWayEnum.RETURN_AND_REFUND.getWay(),
                AfterSaleWayEnum.EXCHANGE.getWay())) {
            var shipment = returnShipmentMapper.selectByAfterSaleId(id);
            boolean manualWaybillSubmitted = afterSale.getLogisticsId() != null
                    && StrUtil.isNotBlank(afterSale.getLogisticsNo());
            ReturnShipmentStatusEnum shipmentStatus = shipment == null ? null : shipment.statusEnum();
            if (!ReturnShipmentStateMachine.canConfirmReceipt(shipmentStatus, manualWaybillSubmitted)) {
                throw exception(AFTER_SALE_CONFIRM_FAIL_STATUS_NOT_BUYER_DELIVERY);
            }
        }
        return afterSale;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void registerExchangeShipment(Long userId, Long id, Long logisticsId, String logisticsNo,
                                         Long merchantId) {
        AfterSaleDO afterSale = tradeAfterSaleMapper.selectByIdForUpdate(id);
        if (afterSale == null || (merchantId != null
                && tradeAfterSaleMapper.selectByIdAndMerchantId(id, merchantId) == null)) {
            throw exception(AFTER_SALE_NOT_FOUND);
        }
        if (!ObjectUtil.equal(afterSale.getWay(), AfterSaleWayEnum.EXCHANGE.getWay())
                || !ObjectUtil.equal(afterSale.getStatus(), AfterSaleStatusEnum.WAIT_EXCHANGE_SHIPMENT.getStatus())) {
            throw exception(AFTER_SALE_EXCHANGE_SHIPMENT_FAIL_STATUS);
        }
        var express = deliveryExpressService.validateDeliveryExpress(logisticsId);
        int updated = merchantId == null
                ? tradeAfterSaleMapper.updateByIdAndStatus(id, AfterSaleStatusEnum.WAIT_EXCHANGE_SHIPMENT.getStatus(),
                        new AfterSaleDO().setStatus(AfterSaleStatusEnum.WAIT_EXCHANGE_RECEIVE.getStatus())
                                .setExchangeLogisticsId(logisticsId).setExchangeLogisticsNo(logisticsNo.trim())
                                .setExchangeDeliveryTime(LocalDateTime.now()))
                : tradeAfterSaleMapper.updateByIdAndStatusAndMerchantId(id,
                        AfterSaleStatusEnum.WAIT_EXCHANGE_SHIPMENT.getStatus(), merchantId,
                        new AfterSaleDO().setStatus(AfterSaleStatusEnum.WAIT_EXCHANGE_RECEIVE.getStatus())
                                .setExchangeLogisticsId(logisticsId).setExchangeLogisticsNo(logisticsNo.trim())
                                .setExchangeDeliveryTime(LocalDateTime.now()));
        if (updated == 0) {
            throw exception(AFTER_SALE_UPDATE_STATUS_FAIL);
        }
        afterSaleLogService.createAfterSaleLog(new AfterSaleLogCreateReqBO().setUserId(userId)
                .setUserType(merchantId == null ? UserTypeEnum.ADMIN.getValue() : UserTypeEnum.MERCHANT.getValue())
                .setAfterSaleId(id).setBeforeStatus(afterSale.getStatus())
                .setAfterStatus(AfterSaleStatusEnum.WAIT_EXCHANGE_RECEIVE.getStatus())
                .setOperateType(AfterSaleOperateTypeEnum.ADMIN_EXCHANGE_SHIPMENT.getType())
                .setContent(StrUtil.format("商家已登记换货运单：{} / {}", express.getName(), logisticsNo.trim())));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    @AfterSaleLog(operateType = AfterSaleOperateTypeEnum.MEMBER_EXCHANGE_RECEIVE)
    public void receiveExchangeAfterSale(Long userId, Long id) {
        completeExchangeReceipt(id, userId);
    }

    @Override
    public int autoReceiveExchangeAfterSale() {
        LocalDateTime cutoff = minusTime(tradeOrderProperties.getReceiveExpireTime());
        List<AfterSaleDO> expired = tradeAfterSaleMapper.selectExchangeWaitingReceiptBefore(
                AfterSaleWayEnum.EXCHANGE.getWay(), AfterSaleStatusEnum.WAIT_EXCHANGE_RECEIVE.getStatus(), cutoff);
        int count = 0;
        for (AfterSaleDO afterSale : expired) {
            try {
                new TransactionTemplate(transactionManager).executeWithoutResult(transaction ->
                        completeExchangeReceipt(afterSale.getId(), null));
                count++;
            } catch (RuntimeException exception) {
                log.error("[autoReceiveExchangeAfterSale][exchange after-sale {} failed]", afterSale.getId(), exception);
            }
        }
        return count;
    }

    private void completeExchangeReceipt(Long id, Long userId) {
        AfterSaleDO afterSale = tradeAfterSaleMapper.selectByIdForUpdate(id);
        if (afterSale == null || (userId != null && !ObjectUtil.equal(afterSale.getUserId(), userId))) {
            throw exception(AFTER_SALE_NOT_FOUND);
        }
        if (!ObjectUtil.equal(afterSale.getWay(), AfterSaleWayEnum.EXCHANGE.getWay())) {
            throw exception(AFTER_SALE_EXCHANGE_RECEIVE_FAIL_STATUS);
        }
        if (ObjectUtil.equal(afterSale.getStatus(), AfterSaleStatusEnum.COMPLETE.getStatus())
                && afterSale.getExchangeReceiveTime() != null) {
            return;
        }
        if (!ObjectUtil.equal(afterSale.getStatus(), AfterSaleStatusEnum.WAIT_EXCHANGE_RECEIVE.getStatus())
                || StrUtil.isBlank(afterSale.getExchangeLogisticsNo())) {
            throw exception(AFTER_SALE_EXCHANGE_RECEIVE_FAIL_STATUS);
        }
        LocalDateTime receivedAt = LocalDateTime.now();
        updateAfterSaleStatus(id, AfterSaleStatusEnum.WAIT_EXCHANGE_RECEIVE.getStatus(), new AfterSaleDO()
                .setStatus(AfterSaleStatusEnum.COMPLETE.getStatus()).setExchangeReceiveTime(receivedAt));
        tradeOrderUpdateService.updateOrderItemWhenAfterSaleExchangeSuccess(afterSale.getOrderId(),
                afterSale.getOrderItemId());
        if (userId == null) {
            createSystemAfterSaleLog(afterSale, afterSale.getStatus(), AfterSaleStatusEnum.COMPLETE.getStatus(),
                    AfterSaleOperateTypeEnum.SYSTEM_AUTO_EXCHANGE_COMPLETE);
        } else {
            AfterSaleLogUtils.setAfterSaleInfo(id, afterSale.getStatus(), AfterSaleStatusEnum.COMPLETE.getStatus());
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    @AfterSaleLog(operateType = AfterSaleOperateTypeEnum.ADMIN_REFUND)
    public void refundAfterSale(Long userId, String userIp, Long id) {
        AfterSaleDO afterSale = tradeAfterSaleMapper.selectByIdForUpdate(id);
        Integer newStatus = refundAfterSaleInternal(userIp, id, afterSale);
        AfterSaleLogUtils.setAfterSaleInfo(afterSale.getId(), afterSale.getStatus(), newStatus);
    }

    private Integer refundAfterSaleInternal(String userIp, Long id) {
        return refundAfterSaleInternal(userIp, id, tradeAfterSaleMapper.selectByIdForUpdate(id));
    }

    private Integer refundAfterSaleInternal(String userIp, Long id, AfterSaleDO afterSale) {
        // Lock the after-sale row across the complete refund claim. This closes the
        // window where two requests both pass WAIT_REFUND and create refunds.
        if (afterSale == null) {
            throw exception(AFTER_SALE_NOT_FOUND);
        }
        if (ObjectUtil.notEqual(afterSale.getStatus(), AfterSaleStatusEnum.WAIT_REFUND.getStatus())) {
            throw exception(AFTER_SALE_REFUND_FAIL_STATUS_NOT_WAIT_REFUND);
        }
        if (afterSale.getPayRefundId() != null) {
            PayRefundRespDTO previous = getPayRefund(afterSale.getPayRefundId());
            if (!PayRefundStatusEnum.isFailure(previous.getStatus())) {
                return afterSale.getStatus();
            }
            validateRefundIdentity(afterSale, previous);
        }

        // Actual buyer-paid return freight is deducted once immediately before creating the refund.
        returnShipmentService.applyRefundDeduction(afterSale);

        Integer newStatus;
        if (ObjUtil.equals(afterSale.getRefundPrice(), 0)) {
            // 特殊：退款为 0 的订单，直接标记为完成（积分商城）。关联案例：https://t.zsxq.com/AQEvL
            completeRefund(afterSale);
            newStatus = AfterSaleStatusEnum.COMPLETE.getStatus();
        } else {
            // 发起退款单。注意，需要在事务提交后，再进行发起，避免重复发起
            createPayRefund(userIp, afterSale);
            newStatus = afterSale.getStatus();  // 特殊：这里状态不变，而是最终 updateAfterSaleRefunded 处理！！！
        }

        return newStatus;
    }

    private void createPayRefund(String userIp, AfterSaleDO afterSale) {
        // 创建退款单
        PayRefundCreateReqDTO createReqDTO = AfterSaleConvert.INSTANCE.convert(userIp, afterSale, tradeOrderProperties)
                .setUserId(afterSale.getUserId()).setUserType(UserTypeEnum.MEMBER.getValue())
                .setReason(StrUtil.format("退款【{}】", afterSale.getSpuName()));
        createReqDTO.setMerchantRefundId(nextRefundKey(afterSale));
        // 旧订单没有商家履约快照，继续由支付渠道决定退款要求。
        TradeOrderItemDO orderItem = tradeOrderQueryService.getOrderItem(afterSale.getOrderItemId());
        if (orderItem != null && orderItem.getSubOrderId() != null && orderItem.getMerchantId() != null) {
            createReqDTO.setFundAllocation(List.of(new PayRefundFundAllocationDTO()
                    .setAfterSaleId(afterSale.getId()).setTradeOrderItemId(orderItem.getId())
                    .setTradeOrderSubId(orderItem.getSubOrderId()).setMerchantId(orderItem.getMerchantId())
                    .setAmount(afterSale.getRefundPrice())));
        }
        Long payRefundId;
        try {
            payRefundId = payRefundApi.createRefund(createReqDTO).getCheckedData();
        } catch (RuntimeException ex) {
            PayRefundRespDTO existing = findPaymentAttempt(createReqDTO.getMerchantRefundId());
            if (existing == null) {
                throw ex;
            }
            validateRefundIdentity(afterSale, existing);
            payRefundId = existing.getId();
        }

        // 更新售后单的退款单号
        tradeAfterSaleMapper.updateById(new AfterSaleDO().setId(afterSale.getId()).setPayRefundId(payRefundId));
    }

    private String nextRefundKey(AfterSaleDO afterSale) {
        return afterSale.getPayRefundId() == null ? afterSale.getId().toString()
                : afterSale.getId() + "-retry-" + afterSale.getPayRefundId();
    }

    private PayRefundRespDTO findPaymentAttempt(String merchantRefundId) {
        return payRefundApi.getRefundByMerchantRefundId(tradeOrderProperties.getPayAppKey(), merchantRefundId).getCheckedData();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    @AfterSaleLog(operateType = AfterSaleOperateTypeEnum.SYSTEM_REFUND_SUCCESS)
    public void updateAfterSaleRefunded(Long id, Long orderId, Long payRefundId) {
        // 1. 校验售后单的状态，并状态待退款
        AfterSaleDO afterSale = tradeAfterSaleMapper.selectByIdForUpdate(id);
        if (afterSale == null) {
            throw exception(AFTER_SALE_NOT_FOUND);
        }
        if (!orderId.equals(afterSale.getOrderId())) {
            throw exception(AFTER_SALE_REFUND_FAIL_REFUND_ORDER_ID_ERROR);
        }
        boolean currentAttempt = payRefundId.equals(afterSale.getPayRefundId());
        if (currentAttempt && AfterSaleStatusEnum.COMPLETE.getStatus().equals(afterSale.getStatus())) {
            return;
        }
        PayRefundRespDTO payRefund = getPayRefund(payRefundId);
        if (!currentAttempt) {
            String expectedKey = nextRefundKey(afterSale);
            if (AfterSaleStatusEnum.WAIT_REFUND.getStatus().equals(afterSale.getStatus())
                    && expectedKey.equals(payRefund.getMerchantRefundId())) {
                PayRefundRespDTO scoped = findPaymentAttempt(expectedKey);
                if (scoped == null || !payRefundId.equals(scoped.getId())) {
                    throw exception(AFTER_SALE_REFUND_FAIL_REFUND_ORDER_ID_ERROR);
                }
                // Reapply a freight deduction rolled back after a lost create response.
                returnShipmentService.applyRefundDeduction(afterSale);
                tradeAfterSaleMapper.updateById(new AfterSaleDO().setId(id).setPayRefundId(payRefundId));
            } else if (PayRefundStatusEnum.isFailure(payRefund.getStatus())) {
                validateRefundIdentity(afterSale, payRefund);
                return; // Delayed notification for a superseded failed attempt.
            } else {
                throw exception(AFTER_SALE_REFUND_FAIL_REFUND_ORDER_ID_ERROR);
            }
        }
        if (ObjectUtil.notEqual(afterSale.getStatus(), AfterSaleStatusEnum.WAIT_REFUND.getStatus())) {
            throw exception(AFTER_SALE_REFUND_FAIL_STATUS_NOT_WAIT_REFUND);
        }

        validatePayRefund(afterSale, payRefund);
        // 3. 处理退款结果
        if (PayRefundStatusEnum.isSuccess(payRefund.getStatus())) {
            // 【情况一：退款成功】
            completeRefund(afterSale);

            // 记录售后日志
            AfterSaleLogUtils.setAfterSaleInfo(afterSale.getId(), afterSale.getStatus(), AfterSaleStatusEnum.COMPLETE.getStatus());
            // 【情况二：退款失败】
        } else if (PayRefundStatusEnum.isFailure(payRefund.getStatus())) {
            // 记录售后日志
            AfterSaleLogUtils.setAfterSaleOperateType(AfterSaleOperateTypeEnum.SYSTEM_REFUND_FAIL);
            AfterSaleLogUtils.setAfterSaleInfo(afterSale.getId(), afterSale.getStatus(), afterSale.getStatus());
        }
    }

    private void completeRefund(AfterSaleDO afterSale) {
        updateAfterSaleStatus(afterSale.getId(), AfterSaleStatusEnum.WAIT_REFUND.getStatus(), new AfterSaleDO()
                .setStatus(AfterSaleStatusEnum.COMPLETE.getStatus()).setRefundTime(LocalDateTime.now()));
        tradeOrderUpdateService.updateOrderItemWhenAfterSaleSuccess(afterSale.getOrderId(), afterSale.getOrderItemId(),
                afterSale.getRefundPrice());
    }

    private PayRefundRespDTO getPayRefund(Long payRefundId) {
        PayRefundRespDTO refund = payRefundApi.getRefund(payRefundId).getCheckedData();
        if (refund == null) {
            throw exception(AFTER_SALE_REFUND_FAIL_REFUND_NOT_FOUND);
        }
        return refund;
    }

    private void validatePayRefund(AfterSaleDO afterSale, PayRefundRespDTO payRefund) {
        // 2.1 校验退款单无退款结果（成功、失败）
        if (!PayRefundStatusEnum.isSuccess(payRefund.getStatus())
            && !PayRefundStatusEnum.isFailure(payRefund.getStatus())) {
            log.error("[validatePayRefund][afterSale({}) payRefund({}) 无退款结果，请进行处理！payRefund 数据是：{}]",
                    afterSale.getId(), payRefund.getId(), toJsonString(payRefund));
            throw exception(AFTER_SALE_REFUND_FAIL_REFUND_NOT_SUCCESS_OR_FAILURE);
        }
        validateRefundIdentity(afterSale, payRefund);
    }

    private void validateRefundIdentity(AfterSaleDO afterSale, PayRefundRespDTO payRefund) {
        // 2.2 校验退款金额一致
        if (ObjectUtil.notEqual(payRefund.getRefundPrice(), afterSale.getRefundPrice())) {
            log.error("[validatePayRefund][afterSale({}) payRefund({}) 退款金额不匹配，请进行处理！afterSale 数据是：{}，payRefund 数据是：{}]",
                    afterSale.getId(), payRefund.getId(), toJsonString(afterSale), toJsonString(payRefund));
            throw exception(AFTER_SALE_REFUND_FAIL_REFUND_PRICE_NOT_MATCH);
        }
        // 2.3 校验退款订单匹配（二次）
        String merchantRefundId = payRefund.getMerchantRefundId();
        if (!afterSale.getOrderId().toString().equals(payRefund.getMerchantOrderId())
                || merchantRefundId == null || !merchantRefundId.matches(afterSale.getId() + "(?:-retry-[0-9]+)?")) {
            log.error("[validatePayRefund][afterSale({}) 退款单不匹配({})，请进行处理！payRefund 数据是：{}]",
                    afterSale.getId(), payRefund.getId(), toJsonString(payRefund));
            throw exception(AFTER_SALE_REFUND_FAIL_REFUND_ORDER_ID_ERROR);
        }
    }

    @Override
    @AfterSaleLog(operateType = AfterSaleOperateTypeEnum.MEMBER_CANCEL)
    public void cancelAfterSale(Long userId, Long id) {
        AfterSaleDO afterSale = tradeAfterSaleMapper.selectByIdAndUserId(id, userId);
        validateBuyerCancellation(afterSale, userId);
        // 顺丰调用不占用售后行锁，撤单结果独立保存，关闭售后失败后可安全重试。
        if (hasActiveReturnShipment(afterSale)) {
            returnShipmentService.cancel(userId, id);
        }
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            // 预约取件和重试下单也会先锁售后单，避免并发预约后直接关闭售后。
            AfterSaleDO locked = tradeAfterSaleMapper.selectByIdForUpdate(id);
            validateBuyerCancellation(locked, userId);
            if (hasActiveReturnShipment(locked)) {
                throw exception(RETURN_SHIPMENT_CANCEL_UNCONFIRMED);
            }
            completeBuyerCancellation(locked);
        });
    }

    private boolean hasActiveReturnShipment(AfterSaleDO afterSale) {
        if (!ObjectUtils.equalsAny(afterSale.getWay(), AfterSaleWayEnum.RETURN_AND_REFUND.getWay(),
                AfterSaleWayEnum.EXCHANGE.getWay())) {
            return false;
        }
        var shipment = returnShipmentMapper.selectByAfterSaleId(afterSale.getId());
        return shipment != null && shipment.statusEnum() != ReturnShipmentStatusEnum.CANCELLED
                && shipment.statusEnum() != ReturnShipmentStatusEnum.CREATE_FAILED;
    }

    private void validateBuyerCancellation(AfterSaleDO afterSale, Long userId) {
        if (afterSale == null || ObjectUtil.notEqual(afterSale.getUserId(), userId)) {
            throw exception(AFTER_SALE_NOT_FOUND);
        }
        if (!ObjectUtils.equalsAny(afterSale.getStatus(), AfterSaleStatusEnum.APPLY.getStatus(),
                AfterSaleStatusEnum.SELLER_AGREE.getStatus(),
                AfterSaleStatusEnum.BUYER_DELIVERY.getStatus())) {
            throw exception(AFTER_SALE_CANCEL_FAIL_STATUS_NOT_APPLY_OR_AGREE_OR_BUYER_DELIVERY);
        }
    }

    private void completeBuyerCancellation(AfterSaleDO afterSale) {
        // 更新售后单的状态为【已取消】
        updateAfterSaleStatus(afterSale.getId(), afterSale.getStatus(), new AfterSaleDO()
                .setStatus(AfterSaleStatusEnum.BUYER_CANCEL.getStatus()));

        // 记录售后日志
        if (AfterSaleWayEnum.EXCHANGE.getWay().equals(afterSale.getWay())) {
            AfterSaleLogUtils.setAfterSaleOperateType(AfterSaleOperateTypeEnum.MEMBER_CANCEL_EXCHANGE);
        }
        AfterSaleLogUtils.setAfterSaleInfo(afterSale.getId(), afterSale.getStatus(),
                AfterSaleStatusEnum.BUYER_CANCEL.getStatus());

        // 更新交易订单项的售后状态为【未申请】
        tradeOrderUpdateService.updateOrderItemWhenAfterSaleCancel(afterSale.getOrderId(), afterSale.getOrderItemId());
    }

    @Override
    public Long getApplyingAfterSaleCount(Long userId) {
        return tradeAfterSaleMapper.selectCountByUserIdAndStatus(userId, AfterSaleStatusEnum.APPLYING_STATUSES);
    }

}
