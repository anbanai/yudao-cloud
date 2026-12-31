package cn.iocoder.yudao.module.trade.service.order;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.map.MapUtil;
import cn.hutool.core.util.ObjectUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.extra.spring.SpringUtil;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.module.member.api.user.MemberUserApi;
import cn.iocoder.yudao.module.product.api.merchant.ProductMerchantApi;
import cn.iocoder.yudao.module.promotion.api.combination.CombinationRecordApi;
import cn.iocoder.yudao.module.member.api.user.dto.MemberUserRespDTO;
import cn.iocoder.yudao.module.trade.controller.admin.logistics.vo.LogisticsTraceRespVO;
import cn.iocoder.yudao.module.trade.controller.admin.aftersale.vo.AfterSaleOrderShipmentRespVO;
import cn.iocoder.yudao.module.trade.controller.admin.order.vo.TradeOrderPageReqVO;
import cn.iocoder.yudao.module.trade.controller.admin.order.vo.TradeOrderFilterOptionsRespVO;
import cn.iocoder.yudao.module.trade.controller.admin.order.vo.TradeOrderReshipmentRespVO;
import cn.iocoder.yudao.module.trade.controller.admin.order.vo.TradeOrderSummaryRespVO;
import cn.iocoder.yudao.module.trade.controller.app.order.vo.AppTradeOrderPageReqVO;
import cn.iocoder.yudao.module.trade.convert.aftersale.AfterSaleConvert;
import cn.iocoder.yudao.module.trade.dal.dataobject.delivery.DeliveryExpressDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.logistics.MerchantShippingCardDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.logistics.TradeLogisticsWaybillDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderItemDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderSubDO;
import cn.iocoder.yudao.module.trade.dal.mysql.logistics.MerchantShippingCardMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.logistics.TradeLogisticsWaybillMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.order.TradeOrderItemMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.order.TradeOrderMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.order.TradeOrderReshipmentMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.order.TradeOrderSubMapper;
import cn.iocoder.yudao.module.trade.dal.redis.RedisKeyConstants;
import cn.iocoder.yudao.module.trade.enums.delivery.DeliveryTypeEnum;
import cn.iocoder.yudao.module.trade.enums.order.TradeOrderRefundStatusEnum;
import cn.iocoder.yudao.module.trade.enums.order.TradeOrderStatusEnum;
import cn.iocoder.yudao.module.trade.enums.order.TradeOrderTypeEnum;
import cn.iocoder.yudao.module.trade.framework.delivery.core.client.ExpressClientFactory;
import cn.iocoder.yudao.module.trade.framework.delivery.core.client.dto.ExpressTrackQueryReqDTO;
import cn.iocoder.yudao.module.trade.framework.delivery.core.client.dto.ExpressTrackRespDTO;
import cn.iocoder.yudao.module.trade.service.delivery.DeliveryExpressService;
import cn.iocoder.yudao.module.trade.service.logistics.LogisticsWaybillService;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

import java.util.*;

import static cn.iocoder.yudao.module.trade.controller.admin.aftersale.vo.AfterSaleOrderShipmentRespVO.TRACK_RETURN_TO_SENDER;
import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.framework.common.util.collection.CollectionUtils.convertSet;
import static cn.iocoder.yudao.module.trade.enums.ErrorCodeConstants.EXPRESS_NOT_EXISTS;
import static cn.iocoder.yudao.module.trade.enums.ErrorCodeConstants.ORDER_NOT_FOUND;

/**
 * 交易订单【读】 Service 实现类
 *
 * @author 芋道源码
 */
@Service
@Slf4j
public class TradeOrderQueryServiceImpl implements TradeOrderQueryService {

    @Resource
    private ExpressClientFactory expressClientFactory;

    @Resource
    private TradeOrderMapper tradeOrderMapper;
    @Resource
    private TradeOrderReshipmentMapper reshipmentMapper;
    @Resource
    private TradeLogisticsWaybillMapper tradeLogisticsWaybillMapper;
    @Resource
    @Lazy // 延迟加载，避免经物流运单服务循环依赖订单更新服务
    private LogisticsWaybillService logisticsWaybillService;
    @Resource
    private TradeOrderItemMapper tradeOrderItemMapper;
    @Resource
    private TradeOrderSubMapper tradeOrderSubMapper;
    @Resource
    private MerchantShippingCardMapper merchantShippingCardMapper;
    @Resource
    private ProductMerchantApi productMerchantApi;

    @Resource
    private DeliveryExpressService deliveryExpressService;

    @Resource
    private MemberUserApi memberUserApi;

    @Resource
    private CombinationRecordApi combinationRecordApi;

    @Override
    public Map<Long, Integer> getCombinationStatuses(Collection<TradeOrderDO> orders) {
        List<Long> ids = orders.stream().filter(order -> TradeOrderTypeEnum.isCombination(order.getType()))
                .map(TradeOrderDO::getId).distinct().toList();
        if (ids.isEmpty()) {
            return Map.of();
        }
        return combinationRecordApi.getStatusesByOrderIds(ids).getCheckedData();
    }

    @Override
    public TradeOrderFilterOptionsRespVO getOrderFilterOptions(Long merchantId) {
        Map<Long, TradeOrderFilterOptionsRespVO.MerchantOption> merchants = new LinkedHashMap<>();
        Map<Long, TradeOrderFilterOptionsRespVO.ShippingCardOption> cards = new LinkedHashMap<>();
        List<MerchantShippingCardDO> configured = merchantShippingCardMapper.selectOrderFilterOptions();
        List<Long> merchantIds = configured.stream().map(MerchantShippingCardDO::getMerchantId).distinct().toList();
        Map<Long, String> names = merchantIds.isEmpty() ? Map.of() : productMerchantApi.getAvailableNames(merchantIds).getCheckedData();
        List<TradeOrderSubDO> snapshots = tradeOrderSubMapper.selectFilterOptions();
        for (TradeOrderSubDO sub : snapshots) {
            if (sub.getMerchantId() == null) {
                continue;
            }
            String merchantName = StrUtil.blankToDefault(names.get(sub.getMerchantId()), sub.getMerchantName());
            merchants.putIfAbsent(sub.getMerchantId(), new TradeOrderFilterOptionsRespVO.MerchantOption()
                    .setId(sub.getMerchantId()).setName(StrUtil.blankToDefault(merchantName, "商家 #" + sub.getMerchantId())));
        }
        for (MerchantShippingCardDO card : configured) {
            Long ownerId = card.getMerchantId();
            var merchant = merchants.computeIfAbsent(ownerId, id -> new TradeOrderFilterOptionsRespVO.MerchantOption()
                    .setId(id).setName(StrUtil.blankToDefault(names.get(id), "商家 #" + id)));
            if (merchantId == null || merchantId.equals(ownerId)) {
                cards.put(card.getId(), new TradeOrderFilterOptionsRespVO.ShippingCardOption()
                        .setId(card.getId()).setName(card.getName()).setSenderCity(card.getSenderCity())
                        .setMerchantId(ownerId).setMerchantName(merchant.getName()));
            }
        }
        // 同一档案优先使用当前配置，缺失时取最近一次履约快照。
        for (TradeOrderSubDO sub : snapshots) {
            if (sub.getMerchantId() != null && sub.getShippingCardId() != null
                    && (merchantId == null || merchantId.equals(sub.getMerchantId()))) {
                cards.putIfAbsent(sub.getShippingCardId(), new TradeOrderFilterOptionsRespVO.ShippingCardOption()
                        .setId(sub.getShippingCardId())
                        .setName(StrUtil.blankToDefault(sub.getShippingCardName(), "发货卡 #" + sub.getShippingCardId()))
                        .setMerchantId(sub.getMerchantId()).setMerchantName(merchants.get(sub.getMerchantId()).getName())
                        .setSenderCity(sub.getSenderCity()).setHistorical(true));
            }
        }
        return new TradeOrderFilterOptionsRespVO().setMerchants(new ArrayList<>(merchants.values()))
                .setShippingCards(new ArrayList<>(cards.values()));
    }

    // =================== Order ===================

    @Override
    public TradeOrderDO getOrder(Long id) {
        return tradeOrderMapper.selectById(id);
    }

    @Override
    public TradeOrderDO getAdminOrderIncludingDeleted(Long id) {
        return tradeOrderMapper.selectByIdIncludingDeleted(id);
    }

    @Override
    public TradeOrderDO getOrder(Long userId, Long id) {
        TradeOrderDO order = tradeOrderMapper.selectById(id);
        if (order != null
                && ObjectUtil.notEqual(order.getUserId(), userId)) {
            return null;
        }
        return order;
    }

    @Override
    public TradeOrderDO getOrderByUserIdAndStatusAndCombination(Long userId, Long combinationActivityId, Integer status) {
        return tradeOrderMapper.selectByUserIdAndCombinationActivityIdAndStatus(userId, combinationActivityId, status);
    }

    @Override
    public List<TradeOrderDO> getOrderList(Collection<Long> ids) {
        if (CollUtil.isEmpty(ids)) {
            return Collections.emptyList();
        }
        return tradeOrderMapper.selectByIds(ids);
    }

    @Override
    public PageResult<TradeOrderDO> getOrderPage(TradeOrderPageReqVO reqVO) {
        // 根据用户查询条件构建用户编号列表
        Set<Long> userIds = buildQueryConditionUserIds(reqVO);
        if (userIds == null) { // 没查询到用户，说明肯定也没他的订单
            return PageResult.empty();
        }

        // 分页查询
        return tradeOrderMapper.selectPage(reqVO, userIds);
    }

    private Set<Long> buildQueryConditionUserIds(TradeOrderPageReqVO reqVO) {
        // 获得 userId 相关的查询
        Set<Long> userIds = new HashSet<>();
        if (StrUtil.isNotEmpty(reqVO.getUserMobile())) {
            MemberUserRespDTO user = memberUserApi.getUserByMobile(reqVO.getUserMobile()).getCheckedData();
            if (user == null) { // 没查询到用户，说明肯定也没他的订单
                return null;
            }
            userIds.add(user.getId());
        }
        if (StrUtil.isNotEmpty(reqVO.getUserNickname())) {
            List<MemberUserRespDTO> users = memberUserApi.getUserListByNickname(reqVO.getUserNickname()).getCheckedData();
            if (CollUtil.isEmpty(users)) { // 没查询到用户，说明肯定也没他的订单
                return null;
            }
            userIds.addAll(convertSet(users, MemberUserRespDTO::getId));
        }
        return userIds;
    }

    @Override
    public TradeOrderSummaryRespVO getOrderSummary(TradeOrderPageReqVO reqVO) {
        // 根据用户查询条件构建用户编号列表
        Set<Long> userIds = buildQueryConditionUserIds(reqVO);
        if (userIds == null) { // 没查询到用户，说明肯定也没他的订单
            return new TradeOrderSummaryRespVO();
        }
        // 查询每个售后状态对应的数量、金额
        List<Map<String, Object>> list = tradeOrderMapper.selectOrderSummaryGroupByRefundStatus(reqVO, userIds);

        TradeOrderSummaryRespVO vo = new TradeOrderSummaryRespVO().setAfterSaleCount(0L).setAfterSalePrice(0L)
                .setOrderCount(0L).setOrderPayPrice(0L).setProductCount(0L);
        for (Map<String, Object> map : list) {
            Long count = MapUtil.getLong(map, "count", 0L);
            Long price = MapUtil.getLong(map, "price", 0L);
            Long productCount = MapUtil.getLong(map, "productCount", 0L);
            // 未退款的计入订单，部分退款、全部退款计入售后
            boolean unrefunded = TradeOrderRefundStatusEnum.NONE.getStatus().equals(MapUtil.getInt(map, "refundStatus"));
            if (unrefunded || TradeOrderStatusEnum.isUndelivered(reqVO.getStatus())) {
                vo.setOrderCount(vo.getOrderCount() + count).setOrderPayPrice(vo.getOrderPayPrice() + price)
                        .setProductCount(vo.getProductCount() + productCount);
            }
            if (!unrefunded) {
                vo.setAfterSaleCount(vo.getAfterSaleCount() + count).setAfterSalePrice(vo.getAfterSalePrice() + price);
            }
        }
        return vo;
    }

    @Override
    public PageResult<TradeOrderDO> getOrderPage(Long userId, AppTradeOrderPageReqVO reqVO) {
        return tradeOrderMapper.selectPage(reqVO, userId);
    }

    @Override
    public Long getOrderCount(Long userId, Integer status, Boolean commentStatus) {
        return tradeOrderMapper.selectCountByUserIdAndStatus(userId, status, commentStatus);
    }

    @Override
    public boolean hasOrderHistory(Long userId) {
        return tradeOrderMapper.selectExistsByUserId(userId);
    }

    @Override
    public AfterSaleOrderShipmentRespVO getAfterSaleOrderShipment(TradeOrderDO order, TradeOrderItemDO item,
                                                                  boolean queryTrack) {
        if (order == null || item == null || !Objects.equals(order.getId(), item.getOrderId())) {
            return null;
        }
        Long logisticsId = order.getLogisticsId();
        String logisticsNo = order.getLogisticsNo();
        AfterSaleOrderShipmentRespVO shipment = new AfterSaleOrderShipmentRespVO()
                .setStatus(order.getStatus()).setDeliveryTime(order.getDeliveryTime()).setReceiveTime(order.getReceiveTime());
        // 拆单时主单发货可能滞后，且其他包裹的单号和时间不属于本售后商品。
        if (item.getSubOrderId() != null) {
            TradeOrderSubDO sub = tradeOrderSubMapper.selectShipmentIncludingDeleted(order.getId(), item.getSubOrderId());
            if (sub == null) {
                return null;
            }
            logisticsId = sub.getLogisticsId();
            logisticsNo = sub.getLogisticsNo();
            shipment.setStatus(sub.getStatus()).setDeliveryTime(sub.getDeliveryTime()).setReceiveTime(sub.getReceiveTime());
        }
        if (!DeliveryTypeEnum.EXPRESS.getType().equals(order.getDeliveryType()) || logisticsId == null) {
            return shipment;
        }
        if (TradeOrderDO.LOGISTICS_ID_NULL.equals(logisticsId)) {
            return shipment.setNoExpress(true);
        }
        DeliveryExpressDO express = deliveryExpressService.getDeliveryExpress(logisticsId);
        if (express != null) {
            shipment.setCarrier(express.getName());
        }
        if (StrUtil.isBlank(logisticsNo)) {
            return shipment;
        }
        shipment.setMaskedWaybillNo(logisticsNo.length() > 4 ? "****" + StrUtil.subSufByLength(logisticsNo, 4) : "****");
        if (queryTrack && express != null) {
            try {
                var tracks = getExpressTrackList(order.getId(), express, logisticsNo, order.getReceiverMobile()).stream()
                        .filter(track -> track.getTime() != null)
                        .sorted(Comparator.comparing(ExpressTrackRespDTO::getTime).reversed()).toList();
                if (!tracks.isEmpty()) {
                    // 原单退回后，后续的「签收」可能是发件仓签收退件。
                    var displayTrack = tracks.stream()
                            .filter(track -> TRACK_RETURN_TO_SENDER.equals(AfterSaleConvert.describeTrack(track)))
                            .findFirst().orElse(tracks.get(0));
                    shipment.setTrackTime(displayTrack.getTime()).setTrackStatus(AfterSaleConvert.describeTrack(displayTrack));
                }
            } catch (RuntimeException ex) {
                // 承运商错误原文可能包含完整运单号或联系方式。
                log.warn("售后原订单物流查询失败，orderId={}, errorType={}", order.getId(), ex.getClass().getSimpleName());
                shipment.setTrackStatus("物流查询失败");
            }
        }
        return shipment;
    }

    @Override
    public List<ExpressTrackRespDTO> getExpressTrackList(Long id, Long userId) {
        // 查询订单
        TradeOrderDO order = tradeOrderMapper.selectByIdAndUserId(id, userId);
        if (order == null) {
            throw exception(ORDER_NOT_FOUND);
        }
        // 查询物流
        return getExpressTrackList(order);
    }

    @Override
    public List<TradeOrderReshipmentRespVO> getReshipments(Long orderId) {
        return reshipmentMapper.selectListByOrderId(orderId).stream().map(row -> new TradeOrderReshipmentRespVO(
                row.getId(), row.getSubOrderId(), row.getLogisticsId(), row.getLogisticsName(), row.getLogisticsNo())).toList();
    }

    @Override
    public List<ExpressTrackRespDTO> getReshipmentTrackList(Long orderId, Long userId, Long subOrderId, Long reshipmentId) {
        TradeOrderDO order = tradeOrderMapper.selectByIdAndUserId(orderId, userId);
        if (order == null) {
            throw exception(ORDER_NOT_FOUND);
        }
        var row = reshipmentMapper.selectByOrderIdAndId(orderId, reshipmentId);
        if (row == null || (subOrderId != null && !subOrderId.equals(row.getSubOrderId()))) {
            throw exception(ORDER_NOT_FOUND);
        }
        return getExpressTrackList(orderId, row.getLogisticsId(), row.getLogisticsNo(), order.getReceiverMobile());
    }

    @Override
    public List<ExpressTrackRespDTO> getPackageTrackList(Long orderId, Long userId, Long subOrderId) {
        TradeOrderDO order = tradeOrderMapper.selectByIdAndUserId(orderId, userId);
        if (order == null) {
            throw exception(ORDER_NOT_FOUND);
        }
        TradeOrderSubDO parcel = tradeOrderSubMapper.selectById(subOrderId);
        if (parcel == null || !orderId.equals(parcel.getOrderId())) {
            throw exception(ORDER_NOT_FOUND);
        }
        if (StrUtil.isBlank(parcel.getLogisticsNo())) {
            return List.of();
        }
        return getExpressTrackList(orderId, parcel.getLogisticsId(), parcel.getLogisticsNo(), order.getReceiverMobile());
    }

    @Override
    public List<ExpressTrackRespDTO> getExpressTrackList(Long id) {
        // 查询订单
        TradeOrderDO order = tradeOrderMapper.selectById(id);
        if (order == null) {
            throw exception(ORDER_NOT_FOUND);
        }
        // 查询物流
        return getExpressTrackList(order);
    }

    @Override
    public int getActivityProductCount(Long userId, Long activityId, TradeOrderTypeEnum type) {
        // 获得订单列表
        List<TradeOrderDO> orders = tradeOrderMapper.selectListByUserIdAndActivityId(userId, activityId, type);
        orders.removeIf(order -> TradeOrderStatusEnum.isCanceled(order.getStatus())); // 过滤掉【已取消】的订单
        if (CollUtil.isEmpty(orders)) {
            return 0;
        }
        // 获得订单项列表
        return tradeOrderItemMapper.selectProductSumByOrderId(convertSet(orders, TradeOrderDO::getId));
    }

    /**
     * 获得订单的物流轨迹
     *
     * @param order 订单
     * @return 物流轨迹
     */
    private List<ExpressTrackRespDTO> getExpressTrackList(TradeOrderDO order) {
        return getExpressTrackList(order.getId(), order.getLogisticsId(), order.getLogisticsNo(), order.getReceiverMobile());
    }

    private List<ExpressTrackRespDTO> getExpressTrackList(Long orderId, Long logisticsId, String logisticsNo, String receiverMobile) {
        if (logisticsId == null) {
            return Collections.emptyList();
        }
        // 查询物流公司
        DeliveryExpressDO express = deliveryExpressService.getDeliveryExpress(logisticsId);
        if (express == null) {
            throw exception(EXPRESS_NOT_EXISTS);
        }
        return getExpressTrackList(orderId, express, logisticsNo, receiverMobile);
    }

    private List<ExpressTrackRespDTO> getExpressTrackList(Long orderId, DeliveryExpressDO express,
                                                          String logisticsNo, String receiverMobile) {
        if ("SF".equalsIgnoreCase(express.getCode())) {
            if (StrUtil.isBlank(logisticsNo)) {
                return Collections.emptyList();
            }
            TradeLogisticsWaybillDO waybill = tradeLogisticsWaybillMapper
                    .selectCreatedByOrderIdAndWaybillNo(orderId, logisticsNo);
            if (waybill != null) {
                return logisticsWaybillService.syncTrace(waybill.getId()).stream()
                        .map(TradeOrderQueryServiceImpl::convertSfTrace).toList();
            }
            return logisticsWaybillService.queryTrace(logisticsNo).stream()
                    .map(TradeOrderQueryServiceImpl::convertSfTrace).toList();
        }
        // 查询物流轨迹
        return getSelf().getExpressTrackList(express.getCode(), logisticsNo, receiverMobile);
    }

    private static ExpressTrackRespDTO convertSfTrace(LogisticsTraceRespVO trace) {
        return new ExpressTrackRespDTO().setTime(trace.getOperateTime()).setContent(trace.getContent());
    }

    /**
     * 查询物流轨迹
     * <p>
     * 缓存的目的：考虑及时性要求不高，但是每次调用需要钱
     *
     * @param code           快递公司编码
     * @param logisticsNo    发货快递单号
     * @param receiverMobile 收、寄件人的电话号码
     * @return 物流轨迹
     */
    @Cacheable(cacheNames = RedisKeyConstants.EXPRESS_TRACK, key = "#code + '-' + #logisticsNo + '-' + #receiverMobile",
            unless = "#result == null")
    public List<ExpressTrackRespDTO> getExpressTrackList(String code, String logisticsNo, String receiverMobile) {
        return expressClientFactory.getDefaultExpressClient().getExpressTrackList(new ExpressTrackQueryReqDTO()
                .setExpressCode(code).setLogisticsNo(logisticsNo).setPhone(receiverMobile));
    }

    // =================== Order Item ===================

    @Override
    public TradeOrderItemDO getOrderItem(Long userId, Long itemId) {
        TradeOrderItemDO orderItem = tradeOrderItemMapper.selectById(itemId);
        if (orderItem != null
                && ObjectUtil.notEqual(orderItem.getUserId(), userId)) {
            return null;
        }
        if (orderItem != null && orderItem.getSubOrderId() != null) {
            TradeOrderSubDO sub = CollUtil.getFirst(tradeOrderSubMapper.selectStatusesByIds(List.of(orderItem.getSubOrderId())));
            orderItem.setSubOrderStatus(sub == null ? null : sub.getStatus());
        }
        return orderItem;
    }

    @Override
    public TradeOrderItemDO getOrderItem(Long id) {
        return tradeOrderItemMapper.selectById(id);
    }

    @Override
    public List<TradeOrderItemDO> getOrderItemListByOrderId(Collection<Long> orderIds) {
        if (CollUtil.isEmpty(orderIds)) {
            return Collections.emptyList();
        }
        List<TradeOrderItemDO> items = tradeOrderItemMapper.selectListByOrderId(orderIds);
        Set<Long> subOrderIds = convertSet(items, TradeOrderItemDO::getSubOrderId);
        if (!subOrderIds.isEmpty()) {
            Map<Long, Integer> statuses = new HashMap<>();
            tradeOrderSubMapper.selectStatusesByIds(subOrderIds).forEach(sub -> statuses.put(sub.getId(), sub.getStatus()));
            items.forEach(item -> item.setSubOrderStatus(statuses.get(item.getSubOrderId())));
        }
        return items;
    }

    @Override
    public List<TradeOrderSubDO> getOrderSubListByOrderId(Long orderId) {
        return tradeOrderSubMapper.selectListByOrderId(orderId);
    }

    @Override
    public List<TradeOrderSubDO> getOrderSubListByOrderIds(Collection<Long> orderIds) {
        return tradeOrderSubMapper.selectListByOrderIds(orderIds);
    }

    @Override
    public List<TradeOrderSubDO> getOrderSubListByOrderIdIncludingDeleted(Long orderId) {
        return tradeOrderSubMapper.selectListByOrderIdIncludingDeleted(orderId);
    }

    /**
     * 获得自身的代理对象，解决 AOP 生效问题
     *
     * @return 自己
     */
    private TradeOrderQueryServiceImpl getSelf() {
        return SpringUtil.getBean(getClass());
    }

}
