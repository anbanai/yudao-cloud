package cn.iocoder.yudao.module.trade.service.logistics;

import cn.hutool.core.util.IdUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.crypto.digest.DigestUtil;
import cn.iocoder.yudao.framework.common.util.json.JsonUtils;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.module.infra.api.file.FileApi;
import cn.iocoder.yudao.module.infra.api.file.dto.FileCreateRespDTO;
import cn.iocoder.yudao.module.product.api.sku.ProductSkuApi;
import cn.iocoder.yudao.module.product.api.sku.dto.ProductSkuRespDTO;
import cn.iocoder.yudao.module.trade.controller.admin.logistics.vo.LogisticsWaybillCreateReqVO;
import cn.iocoder.yudao.module.trade.controller.admin.logistics.vo.LogisticsPrintDeviceOptionRespVO;
import cn.iocoder.yudao.module.trade.controller.admin.logistics.vo.LogisticsWaybillRespVO;
import cn.iocoder.yudao.module.trade.controller.admin.logistics.vo.LogisticsPrintTaskRespVO;
import cn.iocoder.yudao.module.trade.controller.admin.logistics.vo.LogisticsTraceRespVO;
import cn.iocoder.yudao.module.trade.controller.admin.order.vo.TradeOrderDeliveryReqVO;
import cn.iocoder.yudao.module.trade.dal.dataobject.logistics.*;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderItemDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderSubDO;
import cn.iocoder.yudao.module.trade.dal.mysql.logistics.*;
import cn.iocoder.yudao.module.trade.dal.mysql.order.TradeOrderItemMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.order.TradeOrderMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.order.TradeOrderSubMapper;
import cn.iocoder.yudao.module.trade.enums.delivery.DeliveryTypeEnum;
import cn.iocoder.yudao.module.trade.enums.logistics.LogisticsPrintTaskStatusEnum;
import cn.iocoder.yudao.module.trade.enums.logistics.LogisticsWaybillStatusEnum;
import cn.iocoder.yudao.module.trade.enums.order.TradeOrderStatusEnum;
import cn.iocoder.yudao.module.trade.enums.order.TradeOrderRefundStatusEnum;
import cn.iocoder.yudao.module.trade.enums.order.TradeOrderItemAfterSaleStatusEnum;
import cn.iocoder.yudao.module.trade.framework.logistics.sf.SfApiException;
import cn.iocoder.yudao.module.trade.framework.logistics.sf.SfLogisticsClient;
import cn.iocoder.yudao.module.trade.service.order.TradeOrderUpdateService;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.annotation.Resource;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.function.Supplier;

import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.module.trade.enums.ErrorCodeConstants.*;

@Service
public class LogisticsWaybillServiceImpl implements LogisticsWaybillService {

    private static final String SF_DUPLICATE_ORDER = "8016";
    private static final long DEVICE_ONLINE_TIMEOUT_SECONDS = 60;

    @org.springframework.beans.factory.annotation.Value("${yudao.trade.logistics.sf.channel-code:}")
    private String channelCode;

    @Resource private TradeOrderMapper orderMapper;
    @Resource private TradeOrderItemMapper orderItemMapper;
    @Resource private TradeOrderSubMapper orderSubMapper;
    @Resource private TradeLogisticsAccountMapper accountMapper;
    @Resource private MerchantShippingCardMapper shippingCardMapper;
    @Resource private TradeMerchantLogisticsConfigService merchantLogisticsConfigService;
    @Resource private TradeLogisticsWaybillMapper waybillMapper;
    @Resource private TradeWechatLogisticsWaybillMapper wechatWaybillMapper;
    @Resource private TradeLogisticsPrintDeviceMapper deviceMapper;
    @Resource private TradeLogisticsPrintTaskMapper taskMapper;
    @Resource private TradeLogisticsTraceMapper traceMapper;
    @Resource private SfLogisticsClient sfClient;
    @Resource private SfLabelTemplateResolver templateResolver;
    @Resource private LogisticsLabelNormalizer labelNormalizer;
    @Resource private FileApi fileApi;
    @Resource private ProductSkuApi productSkuApi;
    @Resource private TradeOrderUpdateService orderUpdateService;
    @Resource private PlatformTransactionManager transactionManager;

    @Override
    public LogisticsWaybillRespVO createWaybill(LogisticsWaybillCreateReqVO request) {
        return createWaybill(request, null);
    }

    @Override
    public void reconcileWaybill(Long id) {
        TradeLogisticsWaybillDO waybill = waybillMapper.selectById(id);
        if (waybill != null) {
            createWaybill(new LogisticsWaybillCreateReqVO().setOrderId(waybill.getOrderId())
                    .setSubOrderId(waybill.getSubOrderId()), id);
        }
    }

    private LogisticsWaybillRespVO createWaybill(LogisticsWaybillCreateReqVO request, Long reconciliationId) {
        CreationPreparation preparation = inTransaction(() -> prepareCreation(request, reconciliationId));
        if (preparation == null) {
            return null;
        }
        TradeLogisticsWaybillDO waybill = preparation.waybill();
        if (preparation.task() != null) {
            return toResp(waybill, preparation.task()).setReused(preparation.taskReused());
        }
        TradeLogisticsAccountDO account = preparation.account();
        if (preparation.submitToCarrier()) {
            createRemoteWaybill(waybill, account);
        } else if (isAwaitingCarrierResult(waybill)) {
            queryRemoteWaybill(waybill, account);
        }
        if (!LogisticsWaybillStatusEnum.CREATED.name().equals(waybill.getStatus())) {
            return toResp(waybill, null);
        }
        Long deviceId = preparation.deviceId() == null
                ? resolveDeviceId(preparation.subOrder(), null) : preparation.deviceId();
        TradeLogisticsPrintDeviceDO device = preparation.device() == null
                ? getDevice(preparation.merchantId(), deviceId) : preparation.device();
        return createLabelAndTask(waybill, account, device);
    }

    private CreationPreparation prepareCreation(LogisticsWaybillCreateReqVO request, Long reconciliationId) {
        TradeOrderDO order = orderMapper.selectByIdForUpdate(request.getOrderId());
        validateOrder(order);
        TradeOrderSubDO subOrder = validateSubOrder(order, request.getSubOrderId());
        boolean shippable = TradeOrderRefundStatusEnum.NONE.getStatus().equals(order.getRefundStatus())
                ? subOrder.isShippableAfterSale() : orderItemMapper.canShipOrderAfterRefund(order, subOrder);
        if (!shippable) {
            throw exception(ORDER_DELIVERY_FAIL_REFUND_STATUS_NOT_NONE);
        }
        Long merchantId = subOrder.getMerchantId();
        if (subOrder.getShippingCardId() != null && request.getSfDelegateMerchantId() != null) {
            throw exception(LOGISTICS_CONFIGURATION_INVALID, "该履约单已绑定发货地，不能更换代发商家");
        }
        Long deviceId = request.getDeviceId();
        TradeWechatLogisticsWaybillDO wechatWaybill = wechatWaybillMapper.selectByOrderIdForUpdate(order.getId());
        if (wechatWaybill != null && List.of("CREATING", "CREATED", "UNKNOWN")
                .contains(wechatWaybill.getStatus())) {
            throw exception(WECHAT_LOGISTICS_WAYBILL_ALREADY_EXISTS);
        }
        TradeLogisticsWaybillDO waybill = waybillMapper.selectByOrderIdForUpdate(order.getId(), subOrder.getId());
        if (reconciliationId != null && (waybill == null || !reconciliationId.equals(waybill.getId())
                || !isAwaitingCarrierResult(waybill))) {
            return null;
        }
        boolean newRecord = waybill == null || LogisticsWaybillStatusEnum.CANCELLED.name().equals(waybill.getStatus());
        boolean rejected = !newRecord && LogisticsWaybillStatusEnum.FAILED.name().equals(waybill.getStatus())
                && Boolean.TRUE.equals(waybill.getCreationRejected());
        Long delegate = newRecord || rejected ? request.getSfDelegateMerchantId() : waybill.getSfDelegateMerchantId();
        if (reconciliationId == null && !Objects.equals(request.getSfDelegateMerchantId(), delegate)) {
            throw exception(LOGISTICS_CONFIGURATION_INVALID, "请按原运单选择寄件商家后重试");
        }
        Long shippingMerchantId = delegate == null ? merchantId : delegate;
        if (newRecord) {
            deviceId = resolveDeviceId(subOrder, deviceId);
            TradeMerchantLogisticsConfigDO config = subOrder.getShippingCardId() == null
                    ? getShippingConfig(subOrder, null, delegate) : null;
            TradeLogisticsAccountDO account = getAccount(request.getAccountId());
            if (config == null) {
                config = merchantLogisticsConfigService.getRequiredOriginShippingConfig(subOrder, account);
            }
            TradeLogisticsPrintDeviceDO device = getDevice(shippingMerchantId, deviceId);
            String providerOrderNo = "YD-" + TenantContextHolder.getTenantId() + "-" + order.getId() + "-"
                    + (waybill == null ? subOrder.getId().toString() : IdUtil.fastSimpleUUID());
            waybill = new TradeLogisticsWaybillDO().setOrderId(order.getId()).setSubOrderId(subOrder.getId())
                    .setMerchantId(merchantId).setSfDelegateMerchantId(delegate).setOrderNo(order.getNo()).setAccountId(account.getId())
                    .setLogisticsId(account.getLogisticsId()).setRequestedDeviceId(device.getId())
                    .setProviderOrderNo(providerOrderNo).setStatus(LogisticsWaybillStatusEnum.CREATING.name())
                    .setDeliveryStatus("PENDING").setPaperWidthMm(config.getPaperWidthMm())
                    .setPaperHeightMm(config.getPaperHeightMm()).setDpi(config.getDpi())
                    .setTemplateCode(templateResolver.requireTemplate(account, config.getPaperWidthMm(),
                            config.getPaperHeightMm(), config.getDpi()))
                    .setCreateRequestSnapshot(buildCreateSnapshot(config, providerOrderNo, order, subOrder));
            waybillMapper.insert(waybill);
            return new CreationPreparation(account, device, waybill, null, true, false, shippingMerchantId, deviceId, subOrder);
        }

        TradeLogisticsPrintTaskDO task = taskMapper.selectLatestByWaybillIdForUpdate(waybill.getId());
        if (task != null && !LogisticsPrintTaskStatusEnum.FAILED.name().equals(task.getStatus())) {
            return new CreationPreparation(null, null, waybill, task, false, true, shippingMerchantId, null, subOrder);
        }
        if (task != null) {
            deviceId = resolveDeviceId(subOrder, deviceId);
            TradeLogisticsPrintDeviceDO device = getDevice(shippingMerchantId, deviceId);
            TradeLogisticsPrintTaskDO retryTask = newTask(waybill, device);
            taskMapper.insert(retryTask);
            return new CreationPreparation(null, device, waybill, retryTask, false, false, shippingMerchantId, deviceId, subOrder);
        }
        TradeLogisticsAccountDO account = getAccount(waybill.getAccountId());
        if (LogisticsWaybillStatusEnum.FAILED.name().equals(waybill.getStatus())) {
            deviceId = resolveDeviceId(subOrder, deviceId);
            TradeLogisticsPrintDeviceDO device = getDevice(shippingMerchantId, deviceId);
            // 老记录的 FAILED 也可能来自查询失败。有快照时按原请求重试，直到确认顺丰明确拒绝。
            if (Boolean.TRUE.equals(waybill.getCreationRejected()) || waybill.getCreateRequestSnapshot() == null) {
                TradeMerchantLogisticsConfigDO config = getShippingConfig(subOrder, account, delegate);
                if (!Objects.equals(delegate, waybill.getSfDelegateMerchantId())) {
                    waybillMapper.updateDelegateMerchant(waybill.getId(), delegate);
                    waybill.setSfDelegateMerchantId(delegate);
                }
                waybill.setCreateRequestSnapshot(buildCreateSnapshot(config, waybill.getProviderOrderNo(), order, subOrder))
                        .setPaperWidthMm(config.getPaperWidthMm()).setPaperHeightMm(config.getPaperHeightMm())
                        .setDpi(config.getDpi()).setTemplateCode(templateResolver.requireTemplate(account,
                                config.getPaperWidthMm(), config.getPaperHeightMm(), config.getDpi()));
            } else if (delegate != null) {
                // 使用历史快照重新提交仍可能产生新运费，需确认店铺仍接受代发。
                merchantLogisticsConfigService.getRequiredDelegateShippingConfig(delegate);
            }
            waybillMapper.updateById(waybill.setRequestedDeviceId(device.getId())
                    .setCreationRejected(false).setStatus(LogisticsWaybillStatusEnum.CREATING.name()));
            return new CreationPreparation(account, device, waybill, null, true, false, shippingMerchantId, deviceId, subOrder);
        }
        // 旧版本在面单生成成功后才保存纸张。只为已存在的运单补齐其原接入账号上的规格。
        if (waybill.getPaperWidthMm() == null) {
            waybill.setPaperWidthMm(account.getPaperWidthMm()).setPaperHeightMm(account.getPaperHeightMm())
                    .setTemplateCode(account.getTemplateCode()).setDpi(account.getDpi());
            waybillMapper.updateById(waybill);
        }
        // 查询顺丰前无需绑定打印机。仅在确认面单已生成、即将打印时解析当前默认设备。
        return new CreationPreparation(account, null, waybill, null, false, false, shippingMerchantId, null, subOrder);
    }

    private Long resolveDeviceId(TradeOrderSubDO subOrder, Long requested) {
        if (subOrder == null || subOrder.getShippingCardId() == null) return requested;
        MerchantShippingCardDO card = shippingCardMapper.selectById(subOrder.getShippingCardId());
        if (card == null || !Objects.equals(card.getMerchantId(), subOrder.getMerchantId())) {
            throw exception(LOGISTICS_CONFIGURATION_INVALID, "履约单关联的月结卡不存在或不属于当前商家");
        }
        if (card.getDefaultDeviceId() == null) {
            throw exception(LOGISTICS_CONFIGURATION_INVALID, "月结卡当前未配置默认打印工作站");
        }
        // 月结卡是当前配置的唯一来源。忽略旧履约单快照和客户端传入的过期设备 ID。
        return card.getDefaultDeviceId();
    }

    @Override
    public Long getCurrentDefaultDeviceId(TradeOrderSubDO subOrder) {
        if (subOrder == null) return null;
        if (subOrder.getShippingCardId() == null) return subOrder.getDefaultDeviceId();
        MerchantShippingCardDO card = shippingCardMapper.selectById(subOrder.getShippingCardId());
        return card != null && Objects.equals(card.getMerchantId(), subOrder.getMerchantId())
                ? card.getDefaultDeviceId() : null;
    }

    private TradeMerchantLogisticsConfigDO getShippingConfig(TradeOrderSubDO subOrder, TradeLogisticsAccountDO account, Long delegate) {
        if (subOrder.getShippingCardId() != null) {
            return merchantLogisticsConfigService.getRequiredOriginShippingConfig(subOrder, account);
        }
        return delegate == null ? merchantLogisticsConfigService.getRequiredShippingConfig(subOrder.getMerchantId())
                : merchantLogisticsConfigService.getRequiredDelegateShippingConfig(delegate);
    }

    private static boolean isAwaitingCarrierResult(TradeLogisticsWaybillDO waybill) {
        return LogisticsWaybillStatusEnum.CREATING.name().equals(waybill.getStatus())
                || LogisticsWaybillStatusEnum.UNKNOWN.name().equals(waybill.getStatus());
    }

    private String buildCreateSnapshot(TradeMerchantLogisticsConfigDO config, String providerOrderNo,
                                       TradeOrderDO order, TradeOrderSubDO parcel) {
        List<TradeOrderItemDO> items = orderItemMapper.selectListBySubOrderId(parcel.getId()).stream()
                .filter(item -> item.getAfterSaleStatus() == null || TradeOrderItemAfterSaleStatusEnum.isNone(item.getAfterSaleStatus()))
                .toList();
        Map<Long, ProductSkuRespDTO> skus = items.isEmpty() ? Map.of()
                : productSkuApi.getSkuMap(items.stream().map(TradeOrderItemDO::getSkuId).collect(Collectors.toSet()));
        var request = SfLogisticsClient.buildCreateRequest(config, providerOrderNo, order, items, skus);
        if (parcel.getShippingCardId() != null && channelCode != null && !channelCode.isBlank()) {
            request.putArray("extraInfoList").addObject().put("attrName", "channelCode").put("attrVal", channelCode);
        }
        return request.toString();
    }

    private void createRemoteWaybill(TradeLogisticsWaybillDO waybill, TradeLogisticsAccountDO account) {
        try {
            markCreated(waybill, sfClient.createWaybill(account, JsonUtils.parseTree(waybill.getCreateRequestSnapshot())));
        } catch (SfApiException exception) {
            updateFailure(waybill, exception, exception.isUnknownResult() || SF_DUPLICATE_ORDER.equals(exception.getCode()));
        }
    }

    private void queryRemoteWaybill(TradeLogisticsWaybillDO waybill, TradeLogisticsAccountDO account) {
        try {
            markCreated(waybill, sfClient.queryByProviderOrderNo(account, waybill.getProviderOrderNo()));
        } catch (SfApiException exception) {
            updateFailure(waybill, exception, true);
        }
    }

    private LogisticsWaybillRespVO createLabelAndTask(TradeLogisticsWaybillDO waybill,
                                                        TradeLogisticsAccountDO account,
                                                        TradeLogisticsPrintDeviceDO device) {
        try {
            var privateStorage = fileApi.isPrivateMasterSupported();
            if (privateStorage == null || !Boolean.TRUE.equals(privateStorage.getData())) {
                throw exception(LOGISTICS_PRIVATE_STORAGE_REQUIRED);
            }
            byte[] pdf = sfClient.getLabel(account, waybill.getWaybillNo(), waybill.getTemplateCode());
            TradeOrderDO order = orderMapper.selectById(waybill.getOrderId());
            TradeOrderSubDO sub = waybill.getSubOrderId() == null ? null : orderSubMapper.selectById(waybill.getSubOrderId());
            List<TradeOrderItemDO> items = waybill.getSubOrderId() == null
                    ? orderItemMapper.selectListByOrderId(waybill.getOrderId())
                    : orderItemMapper.selectListBySubOrderId(waybill.getSubOrderId());
            items = items.stream().filter(item -> item.getAfterSaleStatus() == null
                    || TradeOrderItemAfterSaleStatusEnum.isNone(item.getAfterSaleStatus())).toList();
            String buyerRemark = sub != null && StrUtil.isNotBlank(sub.getBuyerRemark())
                    ? sub.getBuyerRemark() : order == null ? null : order.getUserRemark();
            byte[] label = labelNormalizer.preparePdf(pdf, waybill.getPaperWidthMm(), waybill.getPaperHeightMm(),
                    waybill.getWaybillNo(), items, buyerRemark);
            String checksum = DigestUtil.sha256Hex(label);
            Long tenantId = TenantContextHolder.getRequiredTenantId();
            FileCreateRespDTO labelFile = fileApi.createPrivateFile(label, waybill.getWaybillNo() + ".pdf",
                    "trade/logistics/" + tenantId + "/labels", "application/pdf");
            return inTransaction(() -> persistLabelAndTask(waybill, device, labelFile, checksum, label.length));
        } catch (RuntimeException exception) {
            inTransaction(() -> {
                TradeLogisticsWaybillDO current = waybillMapper.selectByIdForUpdate(waybill.getId());
                if (current == null) current = waybill;
                current.setErrorCode("LABEL_FAILED").setErrorMessage(StrUtil.maxLength(exception.getMessage(), 1024));
                waybillMapper.updateById(current);
                waybill.setErrorCode(current.getErrorCode()).setErrorMessage(current.getErrorMessage());
                return null;
            });
            return toResp(waybill, null);
        }
    }

    private LogisticsWaybillRespVO persistLabelAndTask(TradeLogisticsWaybillDO waybill,
                                                       TradeLogisticsPrintDeviceDO device,
                                                        FileCreateRespDTO labelFile, String checksum, int labelSize) {
        TradeLogisticsWaybillDO current = waybillMapper.selectByIdForUpdate(waybill.getId());
        if (current == null) current = waybill;
        TradeLogisticsPrintTaskDO existingTask = taskMapper.selectLatestByWaybillId(waybill.getId());
        if (existingTask != null) {
            return toResp(current, existingTask).setReused(true);
        }
        current.setLabelFileId(labelFile.getId()).setLabelUrl(labelFile.getUrl())
                .setLabelContentType("application/pdf").setLabelChecksum(checksum)
                .setLabelSize((long) labelSize).setErrorCode(null).setErrorMessage(null);
        waybillMapper.updateById(current);
        TradeLogisticsPrintTaskDO task = newTask(current, device);
        taskMapper.insert(task);
        return toResp(current, task);
    }

    private void markCreated(TradeLogisticsWaybillDO waybill, SfLogisticsClient.WaybillResult result) {
        inTransaction(() -> {
            TradeLogisticsWaybillDO current = waybillMapper.selectByIdForUpdate(waybill.getId());
            if (current == null) current = waybill;
            if (!isAwaitingCarrierResult(current)) {
                copyRemoteState(current, waybill);
                return null;
            }
            current.setWaybillNo(result.waybillNo()).setStatus(LogisticsWaybillStatusEnum.CREATED.name())
                    .setProviderResponse(StrUtil.maxLength(JsonUtils.toJsonString(result.rawResponse()), 10_000))
                    .setLastSyncTime(LocalDateTime.now()).setErrorCode(null).setErrorMessage(null);
            waybillMapper.updateById(current);
            copyRemoteState(current, waybill);
            return null;
        });
    }

    private void updateFailure(TradeLogisticsWaybillDO waybill, SfApiException exception, boolean unknownResult) {
        inTransaction(() -> {
            TradeLogisticsWaybillDO current = waybillMapper.selectByIdForUpdate(waybill.getId());
            if (current == null) current = waybill;
            if (isAwaitingCarrierResult(current)) {
                current.setStatus(unknownResult ? LogisticsWaybillStatusEnum.UNKNOWN.name()
                                : LogisticsWaybillStatusEnum.FAILED.name())
                        .setCreationRejected(!unknownResult).setErrorCode(exception.getCode())
                        .setErrorMessage(StrUtil.maxLength(exception.getMessage(), 1024));
                waybillMapper.updateById(current);
            }
            copyRemoteState(current, waybill);
            return null;
        });
    }

    private TradeLogisticsPrintTaskDO newTask(TradeLogisticsWaybillDO waybill,
                                               TradeLogisticsPrintDeviceDO device) {
        return new TradeLogisticsPrintTaskDO().setRequestId("REQ-" + IdUtil.fastSimpleUUID())
                .setJobId("JOB-" + IdUtil.fastSimpleUUID()).setOrderId(waybill.getOrderId())
                .setWaybillId(waybill.getId()).setMerchantId(device.getMerchantId() == null
                        ? waybill.getMerchantId() : device.getMerchantId()).setDeviceId(device.getId())
                .setStatus(LogisticsPrintTaskStatusEnum.PENDING.name()).setFormat("application/pdf".equals(waybill.getLabelContentType()) ? "pdf" : "image")
                .setLabelFileId(waybill.getLabelFileId()).setLabelUrl(waybill.getLabelUrl())
                .setChecksum(waybill.getLabelChecksum())
                .setPaperWidthMm(waybill.getPaperWidthMm()).setPaperHeightMm(waybill.getPaperHeightMm())
                .setDpi(waybill.getDpi()).setCopies(1).setTestFlag(false).setAutoRetryCount(0);
    }

    @Override
    public LogisticsWaybillRespVO getWaybill(Long id) {
        TradeLogisticsWaybillDO waybill = waybillMapper.selectById(id);
        if (waybill == null) throw exception(LOGISTICS_WAYBILL_NOT_EXISTS);
        return toResp(waybill, taskMapper.selectLatestByWaybillId(id));
    }

    @Override
    public List<LogisticsWaybillRespVO> getWaybills(Long orderId) {
        List<TradeLogisticsWaybillDO> waybills = waybillMapper.selectListByOrderId(orderId);
        if (waybills.isEmpty()) return List.of();
        var tasksByWaybill = taskMapper.selectListByWaybillIds(waybills.stream().map(TradeLogisticsWaybillDO::getId).toList())
                .stream().collect(Collectors.groupingBy(TradeLogisticsPrintTaskDO::getWaybillId));
        return waybills.stream().map(waybill -> {
            var tasks = tasksByWaybill.getOrDefault(waybill.getId(), List.of());
            var latest = tasks.isEmpty() ? null : tasks.get(0);
            boolean cancellable = LogisticsWaybillStatusEnum.CREATED.name().equals(waybill.getStatus())
                    && "PENDING".equals(waybill.getDeliveryStatus())
                    && (latest == null || LogisticsPrintTaskStatusEnum.PENDING.name().equals(latest.getStatus()))
                    && tasks.stream().noneMatch(task -> LogisticsPrintTaskStatusEnum.SUCCESS.name().equals(task.getStatus()));
            return toResp(waybill, latest).setCancellable(cancellable);
        }).toList();
    }

    @Override
    public Set<Long> getOrderIdsWithSfWaybills(Collection<Long> orderIds) {
        if (orderIds == null || orderIds.isEmpty()) {
            return Collections.emptySet();
        }
        return waybillMapper.selectListWithLabelByOrderIdsAndStatuses(orderIds,
                        List.of(LogisticsWaybillStatusEnum.CREATED.name())).stream()
                .map(TradeLogisticsWaybillDO::getActiveOrderId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
    }

    @Override
    public List<LogisticsPrintTaskRespVO> getPrintTasks() {
        return taskMapper.selectListAll().stream().map(this::toTaskResp).toList();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public LogisticsWaybillRespVO reprint(Long id, Long deviceId) {
        TradeLogisticsWaybillDO waybill = waybillMapper.selectByIdForUpdate(id);
        if (waybill == null || !LogisticsWaybillStatusEnum.CREATED.name().equals(waybill.getStatus())) {
            throw exception(LOGISTICS_WAYBILL_NOT_EXISTS);
        }
        TradeLogisticsPrintTaskDO previous = taskMapper.selectLatestByWaybillIdForUpdate(id);
        if (!canReprint(waybill, previous)) {
            throw exception(LOGISTICS_PRINT_TASK_INVALID_STATE);
        }
        TradeOrderSubDO subOrder = waybill.getSubOrderId() == null ? null : orderSubMapper.selectById(waybill.getSubOrderId());
        deviceId = resolveDeviceId(subOrder, deviceId);
        TradeLogisticsPrintTaskDO task = newTask(waybill, getRetryDevice(waybill,
                waybill.getSfDelegateMerchantId() == null ? waybill.getMerchantId() : waybill.getSfDelegateMerchantId(), deviceId));
        taskMapper.insert(task);
        return toResp(waybill, task);
    }

    @Override
    public void cancelWaybill(Long id) {
        CancellationPreparation preparation = inTransaction(() -> prepareCancellation(id));
        try {
            sfClient.cancelWaybill(preparation.account(), preparation.waybill().getProviderOrderNo());
            inTransaction(() -> {
                TradeLogisticsWaybillDO current = waybillMapper.selectByIdForUpdate(id);
                current.setStatus(LogisticsWaybillStatusEnum.CANCELLED.name()).setCancelledTime(LocalDateTime.now());
                waybillMapper.updateById(current);
                return null;
            });
        } catch (RuntimeException exception) {
            inTransaction(() -> {
                TradeLogisticsWaybillDO current = waybillMapper.selectByIdForUpdate(id);
                current.setStatus(LogisticsWaybillStatusEnum.CANCEL_UNKNOWN.name())
                        .setErrorCode("CANCEL_FAILED").setErrorMessage(StrUtil.maxLength(exception.getMessage(), 1024));
                waybillMapper.updateById(current);
                return null;
            });
            throw exception;
        }
    }

    private CancellationPreparation prepareCancellation(Long id) {
        TradeLogisticsWaybillDO waybill = waybillMapper.selectByIdForUpdate(id);
        if (waybill == null || !List.of(LogisticsWaybillStatusEnum.CREATED.name(),
                        LogisticsWaybillStatusEnum.CANCELLING.name(),
                        LogisticsWaybillStatusEnum.CANCEL_UNKNOWN.name()).contains(waybill.getStatus())
                || !"PENDING".equals(waybill.getDeliveryStatus())) throw exception(LOGISTICS_WAYBILL_NOT_EXISTS);
        TradeLogisticsPrintTaskDO task = taskMapper.selectLatestByWaybillIdForUpdate(id);
        if (taskMapper.hasSuccessfulPrint(id) || task != null && !List.of(LogisticsPrintTaskStatusEnum.PENDING.name(),
                LogisticsPrintTaskStatusEnum.CANCELLED.name()).contains(task.getStatus())) {
            throw exception(LOGISTICS_PRINT_TASK_INVALID_STATE);
        }
        if (task != null) taskMapper.updateById(task.setStatus(LogisticsPrintTaskStatusEnum.CANCELLED.name()));
        waybillMapper.updateById(waybill.setStatus(LogisticsWaybillStatusEnum.CANCELLING.name()));
        return new CancellationPreparation(waybill, task, getAccount(waybill.getAccountId()));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public List<LogisticsTraceRespVO> syncTrace(Long id) {
        TradeLogisticsWaybillDO waybill = waybillMapper.selectById(id);
        if (waybill == null || !LogisticsWaybillStatusEnum.CREATED.name().equals(waybill.getStatus())) {
            throw exception(LOGISTICS_WAYBILL_NOT_EXISTS);
        }
        JsonNode routes = sfClient.queryTrace(getAccount(waybill.getAccountId()), waybill.getWaybillNo());
        for (JsonNode route : extractRoutes(routes)) {
            String content = route.path("remark").asText();
            LocalDateTime time = parseTime(route.path("acceptTime").asText());
            if (StrUtil.isBlank(content) || time == null) {
                continue;
            }
            String status = route.path("opCode").asText();
            String location = route.path("acceptAddress").asText();
            String providerEventId = route.path("id").asText(null);
            if (StrUtil.isBlank(providerEventId)) {
                providerEventId = "poll-" + DigestUtil.sha256Hex(String.join("\u0000", waybill.getWaybillNo(),
                        time.toString(), status, content, location));
            }
            if (traceMapper.selectByWaybillIdAndProviderEventId(id, providerEventId) != null) {
                continue;
            }
            try {
                traceMapper.insert(new TradeLogisticsTraceDO().setWaybillId(id)
                        .setProviderEventId(providerEventId).setStatus(status).setContent(content)
                        .setLocation(location).setOperateTime(time).setRawData(JsonUtils.toJsonString(route)));
            } catch (DuplicateKeyException ignored) {
                // 路由回调与主动查询可能并发写入；唯一键负责最终幂等。
            }
        }
        waybillMapper.updateById(new TradeLogisticsWaybillDO().setId(id).setLastSyncTime(LocalDateTime.now()));
        return traceMapper.selectListByWaybillId(id).stream().map(this::toTraceResp).toList();
    }

    @Override
    public List<LogisticsTraceRespVO> queryTrace(String waybillNo) {
        TradeLogisticsAccountDO account = getAccount(null);
        JsonNode routes = sfClient.queryTrace(account, waybillNo);
        return extractRoutes(routes).stream()
                .filter(route -> StrUtil.isNotBlank(route.path("remark").asText())
                        && parseTime(route.path("acceptTime").asText()) != null)
                .map(route -> new LogisticsTraceRespVO().setStatus(route.path("opCode").asText())
                        .setContent(route.path("remark").asText())
                        .setLocation(route.path("acceptAddress").asText())
                        .setOperateTime(parseTime(route.path("acceptTime").asText())))
                .toList();
    }

    @Override
    public List<LogisticsTraceRespVO> getTrace(Long id) {
        if (waybillMapper.selectById(id) == null) throw exception(LOGISTICS_WAYBILL_NOT_EXISTS);
        return traceMapper.selectListByWaybillId(id).stream().map(this::toTraceResp).toList();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void validateManualDelivery(Long orderId, Long subOrderId, Long logisticsId, String logisticsNo) {
        orderMapper.selectByIdForUpdate(orderId);
        TradeLogisticsWaybillDO waybill = subOrderId == null
                ? waybillMapper.selectActiveByOrderId(orderId)
                : waybillMapper.selectActiveByOrderId(orderId, subOrderId);
        if (waybill == null || !List.of(LogisticsWaybillStatusEnum.CREATING.name(),
                LogisticsWaybillStatusEnum.CREATED.name(), LogisticsWaybillStatusEnum.UNKNOWN.name(),
                LogisticsWaybillStatusEnum.CANCELLING.name(), LogisticsWaybillStatusEnum.CANCEL_UNKNOWN.name())
                .contains(waybill.getStatus())) {
            return;
        }
        throw exception(LOGISTICS_WAYBILL_ALREADY_EXISTS);
    }

    public void validateManualDelivery(Long orderId, Long logisticsId, String logisticsNo) {
        validateManualDelivery(orderId, null, logisticsId, logisticsNo);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deliverManually(TradeOrderDeliveryReqVO request) {
        if (!TradeOrderDO.LOGISTICS_ID_NULL.equals(request.getLogisticsId())
                && (StrUtil.isBlank(request.getLogisticsNo())
                || !request.getLogisticsNo().matches("[A-Za-z0-9-]{1,64}"))) {
            throw exception(ORDER_DELIVERY_FAIL_LOGISTICS_NO_INVALID);
        }
        validateManualDelivery(request.getId(), request.getSubOrderId(), request.getLogisticsId(), request.getLogisticsNo());
        orderUpdateService.deliveryOrder(request);
    }

    private void validateOrder(TradeOrderDO order) {
        if (order == null || !TradeOrderStatusEnum.isUndelivered(order.getStatus())) {
            throw exception(ORDER_DELIVERY_FAIL_STATUS_NOT_UNDELIVERED);
        }
        if (!DeliveryTypeEnum.EXPRESS.getType().equals(order.getDeliveryType())) {
            throw exception(ORDER_DELIVERY_FAIL_DELIVERY_TYPE_NOT_EXPRESS);
        }
    }

    private TradeLogisticsAccountDO getAccount(Long id) {
        TradeLogisticsAccountDO account = id == null ? accountMapper.selectDefaultEnabled() : accountMapper.selectById(id);
        if (account == null) throw exception(LOGISTICS_ACCOUNT_NOT_EXISTS);
        if (account.getStatus() == null || account.getStatus() != 0) throw exception(LOGISTICS_ACCOUNT_DISABLED);
        return account;
    }

    private TradeLogisticsPrintDeviceDO getRetryDevice(TradeLogisticsWaybillDO waybill, Long merchantId, Long deviceId) {
        Long originalId = waybill.getRequestedDeviceId();
        if (originalId != null && (deviceId == null || originalId.equals(deviceId))) {
            TradeLogisticsPrintDeviceDO original = deviceMapper.selectById(originalId);
            if (original != null && (original.getMerchantId() == null
                    || merchantId != null && merchantId.equals(original.getMerchantId()))) {
                if (deviceId != null || merchantId == null || isOnlineDevice(original)) {
                    return requireReadyDevice(original);
                }
            }
        }
        return getDevice(merchantId, deviceId);
    }

    @Override
    public List<LogisticsPrintDeviceOptionRespVO> getPrintDeviceOptions() {
        return deviceMapper.selectOnlineSharedList(LocalDateTime.now().minusSeconds(DEVICE_ONLINE_TIMEOUT_SECONDS))
                .stream().map(device -> new LogisticsPrintDeviceOptionRespVO(device.getId(),
                        StrUtil.blankToDefault(device.getDeviceName(), device.getDeviceCode()))).toList();
    }

    private TradeLogisticsPrintDeviceDO getDevice(Long merchantId, Long deviceId) {
        if (merchantId == null) throw exception(LOGISTICS_DEVICE_NOT_EXISTS);
        LocalDateTime onlineAfter = LocalDateTime.now().minusSeconds(DEVICE_ONLINE_TIMEOUT_SECONDS);
        TradeLogisticsPrintDeviceDO device;
        if (deviceId != null) {
            device = deviceMapper.selectByIdAndMerchantScope(deviceId, merchantId);
        } else {
            device = deviceMapper.selectOnlineEnabled(null, onlineAfter);
            if (device == null) {
                device = deviceMapper.selectOnlineEnabled(merchantId, onlineAfter);
            }
        }
        if (deviceId == null && device == null) {
            throw exception(LOGISTICS_CONFIGURATION_INVALID, "没有在线的顺丰打印工作站，请先启动工作站后重试");
        }
        return requireReadyDevice(device);
    }

    private TradeLogisticsPrintDeviceDO requireReadyDevice(TradeLogisticsPrintDeviceDO device) {
        if (device == null || device.getStatus() == null || device.getStatus() != 0) {
            throw exception(LOGISTICS_DEVICE_NOT_EXISTS);
        }
        if (!isReadyDevice(device)) {
            throw exception(LOGISTICS_DEVICE_NOT_READY);
        }
        if (!isOnlineDevice(device)) {
            throw exception(LOGISTICS_DEVICE_NOT_READY, "打印工作站已离线，请选择最近 60 秒内在线的设备");
        }
        return device;
    }

    private boolean isOnlineDevice(TradeLogisticsPrintDeviceDO device) {
        LocalDateTime lastPollTime = device.getLastPollTime();
        LocalDateTime now = LocalDateTime.now();
        return lastPollTime != null && !lastPollTime.isBefore(now.minusSeconds(DEVICE_ONLINE_TIMEOUT_SECONDS))
                && !lastPollTime.isAfter(now);
    }

    private boolean isReadyDevice(TradeLogisticsPrintDeviceDO device) {
        return Integer.valueOf(0).equals(device.getStatus()) && StrUtil.isBlank(device.getEnrollmentKey())
                && !StrUtil.startWith(device.getDeviceCode(), "pending-");
    }

    private static boolean canReprint(TradeLogisticsWaybillDO waybill, TradeLogisticsPrintTaskDO latest) {
        return LogisticsWaybillStatusEnum.CREATED.name().equals(waybill.getStatus())
                && waybill.getLabelFileId() != null
                && (latest == null || List.of(LogisticsPrintTaskStatusEnum.SUCCESS.name(),
                        LogisticsPrintTaskStatusEnum.FAILED.name(), LogisticsPrintTaskStatusEnum.UNKNOWN.name())
                        .contains(latest.getStatus()));
    }

    private LogisticsWaybillRespVO toResp(TradeLogisticsWaybillDO waybill, TradeLogisticsPrintTaskDO task) {
        TradeOrderSubDO subOrder = waybill.getSubOrderId() == null ? null : orderSubMapper.selectById(waybill.getSubOrderId());
        String monthlyCardMasked = null;
        if (waybill.getCreateRequestSnapshot() != null) {
            String card = JsonUtils.parseTree(waybill.getCreateRequestSnapshot()).path("monthlyCard").textValue();
            if (StrUtil.isNotBlank(card)) {
                monthlyCardMasked = card.length() > 4 ? "****" + StrUtil.subSuf(card, card.length() - 4) : "****";
            }
        }
        return new LogisticsWaybillRespVO().setId(waybill.getId()).setOrderId(waybill.getOrderId())
                .setSubOrderId(waybill.getSubOrderId()).setMerchantId(waybill.getMerchantId())
                .setMerchantName(subOrder == null ? null : subOrder.getMerchantName())
                .setShippingCardId(subOrder == null ? null : subOrder.getShippingCardId())
                .setShippingCardName(subOrder == null ? null : subOrder.getShippingCardName())
                .setSenderCity(subOrder == null ? null : subOrder.getSenderCity())
                .setDefaultDeviceId(getCurrentDefaultDeviceId(subOrder))
                .setSfDelegateMerchantId(waybill.getSfDelegateMerchantId()).setMerchantMonthlyCardMasked(monthlyCardMasked)
                .setOrderNo(waybill.getOrderNo()).setProviderOrderNo(waybill.getProviderOrderNo())
                .setWaybillNo(waybill.getWaybillNo()).setStatus(waybill.getStatus())
                .setReprintable(canReprint(waybill, task))
                .setDeliveryStatus(waybill.getDeliveryStatus()).setPrintStatus(task == null ? null : task.getStatus())
                .setJobId(task == null ? null : task.getJobId()).setDeviceId(task == null ? null : task.getDeviceId())
                .setErrorCode(waybill.getErrorCode()).setErrorMessage(waybill.getErrorMessage())
                .setCreateTime(waybill.getCreateTime());
    }

    private TradeOrderSubDO validateSubOrder(TradeOrderDO order, Long subOrderId) {
        if (subOrderId == null) {
            throw exception(ORDER_DELIVERY_FAIL_STATUS_NOT_UNDELIVERED);
        }
        TradeOrderSubDO subOrder = orderSubMapper.selectById(subOrderId);
        if (subOrder == null || !order.getId().equals(subOrder.getOrderId())
                || !TradeOrderStatusEnum.isUndelivered(subOrder.getStatus())) {
            throw exception(ORDER_DELIVERY_FAIL_STATUS_NOT_UNDELIVERED);
        }
        if (subOrder.getMerchantId() == null) {
            throw exception(TRADE_MERCHANT_LOGISTICS_CONFIG_NOT_EXISTS, subOrderId);
        }
        return subOrder;
    }

    private LogisticsPrintTaskRespVO toTaskResp(TradeLogisticsPrintTaskDO task) {
        return new LogisticsPrintTaskRespVO().setId(task.getId()).setRequestId(task.getRequestId())
                .setJobId(task.getJobId()).setOrderId(task.getOrderId()).setWaybillId(task.getWaybillId())
                .setDeviceId(task.getDeviceId()).setStatus(task.getStatus()).setFormat(task.getFormat())
                .setPaperWidthMm(task.getPaperWidthMm()).setPaperHeightMm(task.getPaperHeightMm())
                .setDpi(task.getDpi()).setCopies(task.getCopies()).setLeaseExpireTime(task.getLeaseExpireTime())
                .setLastError(task.getLastError()).setAutoRetryCount(task.getAutoRetryCount())
                .setCreateTime(task.getCreateTime());
    }

    private LogisticsTraceRespVO toTraceResp(TradeLogisticsTraceDO trace) {
        return new LogisticsTraceRespVO().setId(trace.getId()).setStatus(trace.getStatus())
                .setContent(trace.getContent()).setLocation(trace.getLocation()).setOperateTime(trace.getOperateTime());
    }

    private LocalDateTime parseTime(String value) {
        if (StrUtil.isBlank(value)) return null;
        try { return LocalDateTime.parse(value, DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")); }
        catch (Exception ignored) { return null; }
    }

    private List<JsonNode> extractRoutes(JsonNode response) {
        List<JsonNode> result = new ArrayList<>();
        JsonNode routeResponses = response.path("routeResps");
        if (routeResponses.isArray()) {
            for (JsonNode routeResponse : routeResponses) {
                JsonNode routes = routeResponse.path("routes");
                if (routes.isArray()) {
                    routes.forEach(result::add);
                }
            }
            return result;
        }
        JsonNode routes = response.path("routes");
        if (routes.isArray()) {
            routes.forEach(result::add);
        }
        return result;
    }

    private static void copyRemoteState(TradeLogisticsWaybillDO source, TradeLogisticsWaybillDO target) {
        target.setWaybillNo(source.getWaybillNo()).setStatus(source.getStatus())
                .setProviderResponse(source.getProviderResponse()).setLastSyncTime(source.getLastSyncTime())
                .setErrorCode(source.getErrorCode()).setErrorMessage(source.getErrorMessage());
    }

    private <T> T inTransaction(Supplier<T> supplier) {
        if (transactionManager == null) { // 仅供无 Spring 容器的单元测试使用
            return supplier.get();
        }
        return new TransactionTemplate(transactionManager).execute(status -> supplier.get());
    }

    private record CreationPreparation(TradeLogisticsAccountDO account,
                                       TradeLogisticsPrintDeviceDO device, TradeLogisticsWaybillDO waybill,
                                       TradeLogisticsPrintTaskDO task, boolean submitToCarrier, boolean taskReused,
                                       Long merchantId, Long deviceId, TradeOrderSubDO subOrder) {
    }

    private record CancellationPreparation(TradeLogisticsWaybillDO waybill, TradeLogisticsPrintTaskDO task,
                                           TradeLogisticsAccountDO account) {
    }
}
