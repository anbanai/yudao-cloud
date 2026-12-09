package cn.iocoder.yudao.module.trade.service.order;

import cn.hutool.core.util.DesensitizedUtil;
import cn.hutool.core.util.StrUtil;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.module.pay.api.order.PayOrderApi;
import cn.iocoder.yudao.module.pay.api.order.dto.PayWechatShippingOrderRespDTO;
import cn.iocoder.yudao.module.pay.enums.PayChannelEnum;
import cn.iocoder.yudao.module.system.api.social.SocialClientApi;
import cn.iocoder.yudao.module.system.api.social.dto.SocialWxaShippingOrderDTO.OrderKey;
import cn.iocoder.yudao.module.system.api.social.dto.SocialWxaShippingOrderDTO.Parcel;
import cn.iocoder.yudao.module.system.api.social.dto.SocialWxaShippingOrderDTO.Query;
import cn.iocoder.yudao.module.system.api.social.dto.SocialWxaShippingOrderDTO.ShippingParcel;
import cn.iocoder.yudao.module.system.api.social.dto.SocialWxaShippingOrderDTO.Result;
import cn.iocoder.yudao.module.system.api.social.dto.SocialWxaShippingOrderDTO.Upload;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderItemDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderSubDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeWechatShippingTaskDO;
import cn.iocoder.yudao.module.trade.dal.mysql.order.TradeOrderItemMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.order.TradeOrderMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.order.TradeOrderSubMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.order.TradeWechatShippingTaskMapper;
import cn.iocoder.yudao.module.trade.enums.delivery.DeliveryTypeEnum;
import cn.iocoder.yudao.module.trade.enums.order.TradeOrderStatusEnum;
import cn.iocoder.yudao.module.trade.framework.order.config.TradeOrderProperties;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.framework.common.util.date.LocalDateTimeUtils.UTC_MS_WITH_XXX_OFFSET_FORMATTER;
import static cn.iocoder.yudao.module.trade.enums.ErrorCodeConstants.ORDER_NOT_FOUND;
import static cn.iocoder.yudao.module.trade.enums.ErrorCodeConstants.ORDER_WECHAT_SHIPPING_RETRY_UNAVAILABLE;

@Service
@Slf4j
public class TradeWechatShippingService {

    static final String PENDING = "PENDING";
    static final String RETRY = "RETRY";
    static final String SYNCED = "SYNCED";
    static final String MANUAL_REQUIRED = "MANUAL_REQUIRED";
    private static final long WHOLE_ORDER = 0L;
    private static final int EXPRESS = 1;
    private static final int PICK_UP = 4;
    private static final Set<String> TRANSIENT_ERRORS = Set.of("PAYMENT_IDENTITY_PENDING", "UPSTREAM_UNAVAILABLE",
            "-1", "40001", "42001", "45009", "10060001", "10060002", "10060003", "10060012", "10060019");
    private static final Set<Integer> CONFIRMED_STATES = Set.of(3, 4, 6);

    @Resource
    private TradeOrderProperties properties;
    @Resource
    private TradeWechatShippingTaskMapper taskMapper;
    @Resource
    private TradeOrderMapper orderMapper;
    @Resource
    private TradeOrderItemMapper itemMapper;
    @Resource
    private TradeOrderSubMapper subMapper;
    @Resource
    private PayOrderApi payOrderApi;
    @Resource
    private SocialClientApi socialClientApi;
    @Resource
    private RedissonClient redissonClient;

    private String configuredAppId() {
        Long tenantId = TenantContextHolder.getTenantId();
        return tenantId == null ? null : properties.getYeepayWechatShippingAppIds().get(tenantId);
    }

    private static boolean isYeepayOrder(TradeOrderDO order) {
        return PayChannelEnum.YEEPAY_WX_LITE.getCode().equals(order.getPayChannelCode());
    }

    private String configuredAppId(TradeOrderDO order) {
        return isYeepayOrder(order) ? configuredAppId() : null;
    }

    public boolean isEnabledForOrder(TradeOrderDO order) {
        return StrUtil.isNotBlank(configuredAppId(order));
    }

    /** 在发货或核销事务中固定这次实际履约的物流事实。 */
    public void enqueue(TradeOrderDO order, Long subOrderId, String expressCompany, String trackingNo) {
        String appId = configuredAppId(order);
        if (StrUtil.isBlank(appId)) {
            return;
        }
        long scopeId = subOrderId == null ? WHOLE_ORDER : subOrderId;
        if (taskMapper.selectByOrderIds(List.of(order.getId())).stream()
                .anyMatch(task -> Objects.equals(task.getSubOrderId(), scopeId))) {
            return;
        }
        boolean pickup = DeliveryTypeEnum.PICK_UP.getType().equals(order.getDeliveryType());
        String description = itemMapper.selectListByOrderId(order.getId()).stream()
                .filter(item -> subOrderId == null || subOrderId.equals(item.getSubOrderId()))
                .map(TradeOrderItemDO::getSpuName).filter(StrUtil::isNotBlank).distinct().collect(Collectors.joining("、"));
        String contact = "SF".equalsIgnoreCase(expressCompany) && StrUtil.isNotBlank(order.getReceiverMobile())
                ? DesensitizedUtil.mobilePhone(order.getReceiverMobile()) : null;
        taskMapper.insert(new TradeWechatShippingTaskDO().setOrderId(order.getId()).setSubOrderId(scopeId)
                .setPayOrderId(order.getPayOrderId()).setAppId(appId).setLogisticsType(pickup ? PICK_UP : EXPRESS)
                .setExpressCompany(expressCompany).setTrackingNo(trackingNo).setReceiverContact(contact)
                .setItemDesc(StrUtil.sub(StrUtil.blankToDefault(description, "商城商品"), 0, 120))
                .setStatus(PENDING).setAttempts(0).setNextRetryTime(LocalDateTime.now()));
    }

    public int processPending() {
        if (properties.isYeepayWechatShippingPaused() || StrUtil.isBlank(configuredAppId())) {
            return 0;
        }
        int count = 0;
        for (TradeWechatShippingTaskDO due : taskMapper.selectDue(LocalDateTime.now())) {
            if (process(due)) {
                count++;
            }
        }
        return count;
    }

    private boolean process(TradeWechatShippingTaskDO due) {
        // 同一易宝支付单可能有多个商家履约任务，按支付单串行分次提交微信。
        RLock lock = redissonClient.getLock("trade:wechat-shipping:" + TenantContextHolder.getRequiredTenantId()
                + ":" + due.getPayOrderId());
        if (!lock.tryLock()) {
            return false;
        }
        try {
            TradeWechatShippingTaskDO task = taskMapper.selectById(due.getId());
            LocalDateTime now = LocalDateTime.now();
            if (task == null || !Objects.equals(configuredAppId(), task.getAppId())
                    || !Set.of(PENDING, RETRY).contains(task.getStatus())
                    || task.getNextRetryTime() == null || task.getNextRetryTime().isAfter(now)) {
                return false;
            }
            String error;
            try {
                error = processTask(task, now);
            } catch (RuntimeException ex) {
                log.warn("[process][微信发货任务上游请求异常] taskId={}, orderId={}, payOrderId={}, subOrderId={}, exception={}",
                        task.getId(), task.getOrderId(), task.getPayOrderId(), task.getSubOrderId(),
                        ex.getClass().getSimpleName());
                error = "UPSTREAM_UNAVAILABLE";
            }
            int attempts = task.getAttempts() + 1;
            boolean retry = error != null && TRANSIENT_ERRORS.contains(error) && attempts < 8;
            taskMapper.updateOutcome(task.setAttempts(attempts).setErrorCode(error)
                    .setStatus(error == null ? SYNCED : retry ? RETRY : MANUAL_REQUIRED)
                    .setNextRetryTime(retry ? now.plusMinutes(1L << (attempts - 1)) : null));
            log.info("[process][微信发货任务处理完成] taskId={}, orderId={}, payOrderId={}, subOrderId={}, attempt={}, outcome={}, errorCode={}",
                    task.getId(), task.getOrderId(), task.getPayOrderId(), task.getSubOrderId(), attempts,
                    error == null ? SYNCED : retry ? RETRY : MANUAL_REQUIRED, error);
            return true;
        } finally {
            lock.unlock();
        }
    }

    private String processTask(TradeWechatShippingTaskDO task, LocalDateTime now) {
        if (task.getLogisticsType() == EXPRESS
                && (!StrUtil.isAllNotBlank(task.getExpressCompany(), task.getTrackingNo())
                    || "SF".equalsIgnoreCase(task.getExpressCompany()) && StrUtil.isBlank(task.getReceiverContact()))) {
            return "SHIPPING_INFO_MISSING";
        }
        Long subOrderId = task.getSubOrderId() == WHOLE_ORDER ? null : task.getSubOrderId();
        PaymentOrder payment = resolve(task.getPayOrderId(), task.getOrderId(), subOrderId, task.getAppId());
        if (payment == null) {
            log.warn("[processTask][微信发货支付身份未解析] orderId={}, payOrderId={}, subOrderId={}",
                    task.getOrderId(), task.getPayOrderId(), subOrderId);
            return "PAYMENT_IDENTITY_PENDING";
        }
        return sync(task, payment.payer(), payment.parent(), payment.child(), payment.sharedPaymentDetailCount(), now);
    }

    String sync(TradeWechatShippingTaskDO task, String payer, OrderKey parent, OrderKey child, int sharedPaymentDetailCount, LocalDateTime now) {
        Result result = query(task.getAppId(), child == null ? parent : child);
        if (result.errorCode() != null) {
            return result.errorCode();
        }
        if (!matchesIdentity(result, payer, child == null ? parent : child)) {
            return "PAYMENT_IDENTITY_MISMATCH";
        }
        Result parentResult = result;
        if (child != null) {
            parentResult = query(task.getAppId(), parent);
            if (parentResult.errorCode() != null) {
                return parentResult.errorCode();
            }
            if (!matchesIdentity(parentResult, payer, parent)) {
                return "PAYMENT_IDENTITY_MISMATCH";
            }
        }
        String uploadError;
        if (sharedPaymentDetailCount > 1) {
            uploadError = syncSplit(task, payer, parent, result, sharedPaymentDetailCount, now);
        } else if (result.finishShipping() || !result.parcels().isEmpty() || !Objects.equals(result.orderState(), 1)) {
            // 微信已存在发货信息时，重复上传可能消耗唯一的更正机会。
            uploadError = matchesShipping(task, result) ? null : "SHIPPING_MISMATCH";
        } else {
            uploadError = upload(task, payer, parent, child, now, null, null);
        }
        if (uploadError != null) {
            return uploadError;
        }
        OrderKey receiptKey = child == null ? parent : child;
        task.setTransactionId(parentResult.transactionId()).setMerchantId(parent.merchantId())
                .setMerchantTradeNo(parent.merchantTradeNo()).setPayerOpenId(payer)
                .setReceiptTransactionId(result.transactionId()).setReceiptMerchantId(receiptKey.merchantId())
                .setReceiptMerchantTradeNo(receiptKey.merchantTradeNo());
        return null;
    }

    private String syncSplit(TradeWechatShippingTaskDO current, String payer, OrderKey key, Result remote,
                             int detailCount, LocalDateTime now) {
        List<TradeOrderSubDO> subs = subMapper.selectListByOrderId(current.getOrderId());
        Set<Long> activeIds = subs.stream().filter(sub -> !TradeOrderStatusEnum.isCanceled(sub.getStatus()))
                .map(TradeOrderSubDO::getId).collect(Collectors.toSet());
        if (subs.size() != detailCount || !activeIds.contains(current.getSubOrderId())) {
            return "SHIPPING_MISMATCH";
        }
        List<TradeWechatShippingTaskDO> tasks = getTasks(current.getOrderId()).stream()
                .filter(task -> activeIds.contains(task.getSubOrderId()))
                .sorted(Comparator.comparing(TradeWechatShippingTaskDO::getSubOrderId)).toList();
        if (tasks.isEmpty() || tasks.stream().anyMatch(task -> !Objects.equals(current.getPayOrderId(), task.getPayOrderId())
                || !Objects.equals(current.getAppId(), task.getAppId()) || !Objects.equals(EXPRESS, task.getLogisticsType())
                || !StrUtil.isAllNotBlank(task.getExpressCompany(), task.getTrackingNo(), task.getItemDesc())
                || "SF".equalsIgnoreCase(task.getExpressCompany()) && StrUtil.isBlank(task.getReceiverContact()))) {
            return "SHIPPING_INFO_MISSING";
        }
        List<ShippingParcel> parcels = tasks.stream().map(task -> new ShippingParcel(task.getExpressCompany(),
                task.getTrackingNo(), task.getItemDesc(), task.getReceiverContact())).toList();
        Set<Parcel> expected = parcels.stream().map(item -> new Parcel(item.expressCompany(), item.trackingNo()))
                .collect(Collectors.toSet());
        boolean complete = tasks.size() == activeIds.size();
        if (activeIds.size() > 15 || expected.size() != parcels.size()) {
            return "INVALID_SPLIT_SHIPPING";
        }
        if (!expected.containsAll(remote.parcels()) || !remote.parcels().isEmpty()
                && (!Objects.equals(remote.deliveryMode(), 2) || !Objects.equals(remote.logisticsType(), EXPRESS))) {
            return "SHIPPING_MISMATCH";
        }
        boolean sameParcels = expected.equals(Set.copyOf(remote.parcels()));
        if (sameParcels && remote.finishShipping() == complete) {
            return null;
        }
        if (remote.finishShipping() || !(Objects.equals(remote.orderState(), 1) || Objects.equals(remote.orderState(), 2))) {
            return "SHIPPING_MISMATCH";
        }
        return upload(current, payer, key, null, now, parcels, complete);
    }

    private String upload(TradeWechatShippingTaskDO task, String payer, OrderKey parent, OrderKey child,
                          LocalDateTime now, List<ShippingParcel> parcels, Boolean allDelivered) {
        log.info("[sync][调用微信发货上传接口] orderId={}, payOrderId={}, subOrderId={}, logisticsType={}",
                task.getOrderId(), task.getPayOrderId(), task.getSubOrderId(), task.getLogisticsType());
        Result upload = socialClientApi.uploadWxaShippingOrder(new Upload(task.getAppId(), payer, parent, child,
                task.getLogisticsType(), task.getExpressCompany(), task.getTrackingNo(), task.getItemDesc(),
                task.getReceiverContact(), now.atZone(ZoneId.systemDefault()).format(UTC_MS_WITH_XXX_OFFSET_FORMATTER),
                parcels, allDelivered)).getCheckedData();
        log.info("[sync][微信发货上传接口返回] orderId={}, payOrderId={}, subOrderId={}, errorCode={}",
                task.getOrderId(), task.getPayOrderId(), task.getSubOrderId(), upload.errorCode());
        return upload.errorCode();
    }

    private static boolean matchesShipping(TradeWechatShippingTaskDO task, Result result) {
        return result.finishShipping() && Objects.equals(task.getLogisticsType(), result.logisticsType())
                && (task.getLogisticsType() == PICK_UP || result.parcels().size() == 1
                    && result.parcels().stream().anyMatch(parcel -> Objects.equals(task.getTrackingNo(), parcel.trackingNo())
                        && Objects.equals(task.getExpressCompany(), parcel.expressCompany())));
    }

    private static boolean matchesIdentity(Result result, String payer, OrderKey key) {
        return Objects.equals(payer, result.openId()) && (key.hasTransactionId()
                ? Objects.equals(key.transactionId(), result.transactionId())
                : Objects.equals(key.merchantId(), result.merchantId())
                    && Objects.equals(key.merchantTradeNo(), result.merchantTradeNo()));
    }

    private Result query(String appId, OrderKey key) {
        return socialClientApi.queryWxaShippingOrder(new Query(appId, key)).getCheckedData();
    }

    boolean isConfirmed(String appId, String payer, OrderKey key) {
        Result result = query(appId, key);
        return result.errorCode() == null && matchesIdentity(result, payer, key)
                && result.orderState() != null && CONFIRMED_STATES.contains(result.orderState());
    }

    public boolean requiresReceiptVerification(TradeOrderDO order) {
        return isYeepayOrder(order) && !taskMapper.selectByOrderIds(List.of(order.getId())).isEmpty();
    }

    public boolean verifyReceipt(TradeOrderDO order) {
        List<TradeWechatShippingTaskDO> tasks = getTasks(order.getId());
        if (tasks.isEmpty()) {
            return false;
        }
        String appId = tasks.get(0).getAppId();
        Map<Long, TradeWechatShippingTaskDO> tasksBySubOrder = tasks.stream()
                .collect(Collectors.toMap(TradeWechatShippingTaskDO::getSubOrderId, task -> task));
        List<TradeOrderSubDO> subs = subMapper.selectListByOrderId(order.getId());
        if (subs.isEmpty()) {
            return verifyReceipt(order, null, appId, tasksBySubOrder.get(WHOLE_ORDER));
        }
        List<TradeOrderSubDO> active = subs.stream().filter(sub -> !TradeOrderStatusEnum.isCanceled(sub.getStatus())).toList();
        return !active.isEmpty() && active.stream().allMatch(sub ->
                verifyReceipt(order, sub.getId(), appId, tasksBySubOrder.get(sub.getId())));
    }

    private boolean verifyReceipt(TradeOrderDO order, Long subOrderId, String appId, TradeWechatShippingTaskDO task) {
        try {
            if (task != null && SYNCED.equals(task.getStatus()) && StrUtil.isNotBlank(task.getPayerOpenId())) {
                OrderKey key = new OrderKey(task.getReceiptTransactionId(), task.getReceiptMerchantId(),
                        task.getReceiptMerchantTradeNo());
                if (key.valid()) {
                    return isConfirmed(task.getAppId(), task.getPayerOpenId(), key);
                }
            }
            PaymentOrder payment = resolve(order.getPayOrderId(), order.getId(), subOrderId, appId);
            return payment != null && isConfirmed(appId, payment.payer(),
                    payment.child() == null ? payment.parent() : payment.child());
        } catch (RuntimeException ex) {
            log.warn("[verifyReceipt][订单({})查询微信收货状态异常: {}]", order.getId(), ex.getClass().getSimpleName());
            return false;
        }
    }

    private PaymentOrder resolve(Long payOrderId, Long orderId, Long subOrderId, String appId) {
        PayWechatShippingOrderRespDTO payment = payOrderApi.getWechatShippingOrder(payOrderId, orderId, subOrderId)
                .getCheckedData();
        if (payment == null || StrUtil.isBlank(appId) || !Objects.equals(appId, payment.getAppId()) || StrUtil.isBlank(payment.getPayerOpenId())) {
            return null;
        }
        OrderKey parent = new OrderKey(payment.getTransactionId(), payment.getMerchantId(), payment.getMerchantTradeNo());
        OrderKey child = payment.isCombined() ? new OrderKey(payment.getChildTransactionId(), payment.getChildMerchantId(),
                payment.getChildMerchantTradeNo()) : null;
        if (child != null && (!parent.hasTransactionId() || !child.hasTransactionId())) {
            // 微信要求合单的两级键类型一致。任意一级缺交易号时，尝试两级均用商户侧订单键。
            parent = new OrderKey(null, parent.merchantId(), parent.merchantTradeNo());
            child = new OrderKey(null, child.merchantId(), child.merchantTradeNo());
        }
        if (!parent.valid() || child != null && (!child.valid() || sameOrder(parent, child))) {
            return null;
        }
        return new PaymentOrder(payment.getPayerOpenId(), parent, child, payment.getSharedPaymentDetailCount());
    }

    private static boolean sameOrder(OrderKey first, OrderKey second) {
        return first.hasTransactionId() ? Objects.equals(first.transactionId(), second.transactionId()) : first.equals(second);
    }

    private record PaymentOrder(String payer, OrderKey parent, OrderKey child, int sharedPaymentDetailCount) {
    }

    public Map<Long, Receipt> getReceipts(Collection<TradeOrderDO> orders) {
        List<TradeOrderDO> delivered = orders.stream().filter(TradeWechatShippingService::isYeepayOrder)
                .filter(order -> TradeOrderStatusEnum.isDelivered(order.getStatus())).toList();
        Map<Long, List<TradeWechatShippingTaskDO>> tasksByOrder = taskMapper
                .selectByOrderIds(delivered.stream().map(TradeOrderDO::getId).toList()).stream()
                .collect(Collectors.groupingBy(TradeWechatShippingTaskDO::getOrderId));
        return tasksByOrder.entrySet().stream()
                .collect(Collectors.toMap(Map.Entry::getKey, entry -> receipt(entry.getValue())));
    }

    private static Receipt receipt(List<TradeWechatShippingTaskDO> tasks) {
        if (tasks.isEmpty() || tasks.stream().anyMatch(task -> !SYNCED.equals(task.getStatus()))) {
            return new Receipt(true, null, null, null);
        }
        List<OrderKey> keys = tasks.stream().map(task -> StrUtil.isNotBlank(task.getTransactionId())
                ? new OrderKey(task.getTransactionId(), null, null)
                : new OrderKey(null, task.getMerchantId(), task.getMerchantTradeNo())).distinct().toList();
        OrderKey key = keys.size() == 1 && keys.get(0).valid() ? keys.get(0) : new OrderKey(null, null, null);
        return new Receipt(true, key.transactionId(), key.merchantId(), key.merchantTradeNo());
    }

    public record Receipt(boolean required, String transactionId, String merchantId, String merchantTradeNo) {
    }

    public List<TradeWechatShippingTaskDO> getTasks(Long orderId) {
        return taskMapper.selectByOrderIds(List.of(orderId));
    }

    @Transactional(rollbackFor = Exception.class)
    public void retry(Long orderId, Long subOrderId) {
        TradeOrderDO order = orderMapper.selectByIdForUpdate(orderId);
        if (order == null) {
            throw exception(ORDER_NOT_FOUND);
        }
        if (StrUtil.isBlank(configuredAppId(order))) {
            throw exception(ORDER_WECHAT_SHIPPING_RETRY_UNAVAILABLE);
        }
        List<TradeWechatShippingTaskDO> tasks = getTasks(orderId).stream()
                .filter(task -> subOrderId == null || Objects.equals(subOrderId, task.getSubOrderId())).toList();
        if (tasks.isEmpty()) {
            throw exception(ORDER_WECHAT_SHIPPING_RETRY_UNAVAILABLE);
        }
        LocalDateTime now = LocalDateTime.now();
        tasks.forEach(task -> taskMapper.queueRetry(task, now));
    }
}
