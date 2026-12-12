package cn.iocoder.yudao.module.trade.service.logistics;

import cn.hutool.core.util.ObjUtil;
import cn.hutool.core.util.StrUtil;
import cn.iocoder.yudao.framework.common.util.json.JsonUtils;
import cn.iocoder.yudao.framework.tenant.core.util.TenantUtils;
import cn.iocoder.yudao.module.infra.api.file.FileApi;
import cn.iocoder.yudao.module.trade.controller.admin.order.vo.TradeOrderDeliveryReqVO;
import cn.iocoder.yudao.module.trade.controller.internal.logistics.vo.PrintBridgeStatusReqVO;
import cn.iocoder.yudao.module.trade.controller.internal.logistics.vo.PrintBridgeTaskRespVO;
import cn.iocoder.yudao.module.trade.dal.dataobject.logistics.TradeLogisticsPrintDeviceDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.logistics.TradeLogisticsPrintEventDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.logistics.TradeLogisticsPrintTaskDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.logistics.TradeLogisticsWaybillDO;
import cn.iocoder.yudao.module.trade.dal.mysql.logistics.TradeLogisticsPrintDeviceMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.logistics.TradeLogisticsPrintEventMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.logistics.TradeLogisticsPrintTaskMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.logistics.TradeLogisticsWaybillMapper;
import cn.iocoder.yudao.module.trade.enums.logistics.LogisticsPrintTaskStatusEnum;
import cn.iocoder.yudao.module.trade.enums.logistics.LogisticsWaybillStatusEnum;
import cn.iocoder.yudao.module.trade.service.order.TradeOrderUpdateService;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderDO;
import cn.iocoder.yudao.module.trade.dal.mysql.order.TradeOrderMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.order.TradeOrderSubMapper;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderSubDO;
import cn.iocoder.yudao.module.trade.enums.order.TradeOrderStatusEnum;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.net.URI;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Pattern;
import java.util.function.Supplier;

import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.module.trade.enums.ErrorCodeConstants.*;

@Slf4j
@Service
public class LogisticsPrintBridgeServiceImpl implements LogisticsPrintBridgeService {

    private static final int LABEL_URL_EXPIRATION_SECONDS = 15 * 60;
    private static final int ENROLLMENT_TTL_MINUTES = 10;
    private static final int MAX_AUTOMATIC_DOWNLOAD_RETRIES = 3;
    private static final Pattern URL_WITH_QUERY = Pattern.compile("(?i)(https?://[^\\s?()]+)\\?[^\\s)]+");
    private static final String SUBMITTED_TO_SYSTEM_PRINT_QUEUE = "submitted to system print queue";

    @Resource
    private TradeLogisticsPrintDeviceMapper deviceMapper;
    @Resource
    private TradeLogisticsPrintTaskMapper taskMapper;
    @Resource
    private TradeLogisticsPrintEventMapper eventMapper;
    @Resource
    private TradeLogisticsWaybillMapper waybillMapper;
    @Resource
    private TradeOrderUpdateService orderUpdateService;
    @Resource
    private FileApi fileApi;
    @Resource
    private TradeOrderMapper orderMapper;
    @Resource
    private TradeOrderSubMapper subOrderMapper;
    @Resource
    private PlatformTransactionManager transactionManager;

    @Override
    public TradeLogisticsPrintDeviceDO authenticate(String token, String deviceCode, String deviceName) {
        // PrintBridge 的官方配置导入协议不会迁移 device_id/device_name。首次连接使用短时效的
        // 设备专属 Token 采纳本机已有身份；绑定完成后，如果设备头存在则继续严格校验。
        if (StrUtil.isBlank(token) || token.length() > 512 || (deviceCode != null && deviceCode.length() > 128)) {
            throw exception(LOGISTICS_DEVICE_AUTH_FAILED);
        }
        String tokenHash = LogisticsTokenUtils.hash(token);
        TradeLogisticsPrintDeviceDO device = deviceMapper.selectByTokenHashIgnoreTenant(tokenHash);
        if (device == null || device.getStatus() == null || device.getStatus() != 0) {
            throw exception(LOGISTICS_DEVICE_AUTH_FAILED);
        }
        if (isPending(device)) {
            if (device.getTokenCreatedTime() == null
                    || device.getTokenCreatedTime().isBefore(LocalDateTime.now().minusMinutes(ENROLLMENT_TTL_MINUTES))) {
                throw exception(LOGISTICS_DEVICE_AUTH_FAILED, "PrintBridge 配置已过期，请重新下载");
            }
            String adoptedDeviceCode = StrUtil.blankToDefault(deviceCode, device.getDeviceCode());
            if (StrUtil.isBlank(adoptedDeviceCode)) {
                throw exception(LOGISTICS_DEVICE_AUTH_FAILED);
            }
            // 官方配置导入会忽略 device_name。保留平台生成的商家工作站名称，避免首次轮询
            // 用 PrintBridge 的电脑本机名或默认名覆盖数据库中的可识别名称。
            String adoptedName = device.getDeviceName();
            try {
                if (deviceMapper.bindPendingDevice(device.getId(), tokenHash, adoptedDeviceCode, adoptedName) > 0) {
                    device.setDeviceCode(adoptedDeviceCode).setDeviceName(adoptedName);
                } else {
                    device = deviceMapper.selectByTokenHashIgnoreTenant(tokenHash);
                    if (device == null || !Integer.valueOf(0).equals(device.getStatus()) || isPending(device)) {
                        throw exception(LOGISTICS_DEVICE_AUTH_FAILED);
                    }
                }
            } catch (DuplicateKeyException exception) {
                throw exception(LOGISTICS_DEVICE_AUTH_FAILED);
            }
        }
        if (StrUtil.isNotBlank(deviceCode) && !StrUtil.equals(device.getDeviceCode(), deviceCode)) {
            throw exception(LOGISTICS_DEVICE_AUTH_FAILED);
        }
        return device;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public PrintBridgeTaskRespVO pull(TradeLogisticsPrintDeviceDO device, String deviceName) {
        return TenantUtils.execute(device.getTenantId(), () -> pullInTenant(device, deviceName));
    }

    private PrintBridgeTaskRespVO pullInTenant(TradeLogisticsPrintDeviceDO device, String deviceName) {
        LocalDateTime now = LocalDateTime.now();
        TradeLogisticsPrintDeviceDO heartbeat = new TradeLogisticsPrintDeviceDO().setId(device.getId())
                .setLastPollTime(now);
        if (!hasGeneratedWorkstationName(device)) {
            heartbeat.setDeviceName(StrUtil.blankToDefault(sanitizeHeaderDeviceName(deviceName), device.getDeviceName()));
        }
        deviceMapper.updateById(heartbeat);
        TradeLogisticsPrintTaskDO task = taskMapper.selectClaimable(device.getId(), now);
        if (task == null) {
            return null;
        }
        LogisticsPrintTaskStatusEnum current = LogisticsPrintTaskStatusEnum.valueOf(task.getStatus());
        if (current == LogisticsPrintTaskStatusEnum.PENDING
                || (current == LogisticsPrintTaskStatusEnum.DISPATCHED
                && task.getLeaseExpireTime() != null && task.getLeaseExpireTime().isBefore(now))) {
            task.setStatus(LogisticsPrintTaskStatusEnum.DISPATCHED.name())
                    .setDispatchedTime(ObjUtil.defaultIfNull(task.getDispatchedTime(), now))
                    .setLeaseExpireTime(now.plusSeconds(60));
            taskMapper.updateById(task);
        }
        if (task.getLabelFileId() == null) {
            throw exception(LOGISTICS_PRIVATE_STORAGE_REQUIRED);
        }
        String fileUrl = fileApi.presignGetUrl(task.getLabelFileId(), LABEL_URL_EXPIRATION_SECONDS).getCheckedData();
        validateTemporaryHttpsUrl(fileUrl);
        // Leave printer selection to PrintBridge so each job uses the workstation's current system default.
        return new PrintBridgeTaskRespVO().setType("print").setRequestId(task.getRequestId())
                .setJobId(task.getJobId()).setFormat(task.getFormat()).setFileUrl(fileUrl)
                .setCopies(task.getCopies()).setPaper(new PrintBridgeTaskRespVO.Paper()
                        .setWidthMm(task.getPaperWidthMm()).setHeightMm(task.getPaperHeightMm()));
    }

    private static boolean isPending(TradeLogisticsPrintDeviceDO device) {
        return StrUtil.equals(device.getEnrollmentKey(), "ACTIVE")
                || StrUtil.startWith(device.getDeviceCode(), "pending-");
    }

    private static boolean hasGeneratedWorkstationName(TradeLogisticsPrintDeviceDO device) {
        if (StrUtil.isBlank(device.getDeviceCode()) || StrUtil.isBlank(device.getDeviceName())) {
            return false;
        }
        String generatedSuffix = "-" + device.getDeviceCode();
        return device.getDeviceName().endsWith(generatedSuffix);
    }

    private static String sanitizeHeaderDeviceName(String value) {
        String candidate = StrUtil.trim(value);
        if (StrUtil.isBlank(candidate)) {
            return null;
        }
        for (int i = 0; i < candidate.length(); i++) {
            char character = candidate.charAt(i);
            if (character < 0x20 || character > 0x7e) {
                return null;
            }
        }
        return StrUtil.sub(candidate, 0, 128);
    }

    @Override
    public void report(TradeLogisticsPrintDeviceDO device, PrintBridgeStatusReqVO request) {
        TenantUtils.execute(device.getTenantId(), () -> {
            TradeLogisticsPrintTaskDO task = inTransaction(() -> reportInTenant(device, request));
            if (task == null || !LogisticsPrintTaskStatusEnum.SUCCESS.name().equals(task.getStatus())
                    || Boolean.TRUE.equals(task.getTestFlag())) {
                return;
            }
            try {
                inTransaction(() -> {
                    // 同一主订单的商家可能同时完成打印。串行推进子单，确保最后一单能更新主订单。
                    orderMapper.selectByIdForUpdate(task.getOrderId());
                    deliver(waybillMapper.selectByIdForUpdate(task.getWaybillId()));
                    return null;
                });
            } catch (RuntimeException exception) {
                // success 已独立提交，补偿任务稍后继续发货，不能让设备重复打印。
                log.error("[report][打印成功但订单发货失败，taskId={}]", task.getId(), exception);
            }
        });
    }

    private TradeLogisticsPrintTaskDO reportInTenant(TradeLogisticsPrintDeviceDO device,
                                                      PrintBridgeStatusReqVO request) {
        if (StrUtil.isBlank(request.getJobId())) {
            throw exception(LOGISTICS_PRINT_TASK_INVALID_STATE);
        }
        TradeLogisticsPrintTaskDO task = taskMapper.selectByJobIdForUpdate(request.getJobId());
        if (task == null || !device.getId().equals(task.getDeviceId())
                || device.getMerchantId() != null && !Objects.equals(task.getMerchantId(), device.getMerchantId())) {
            throw exception(LOGISTICS_PRINT_TASK_NOT_EXISTS);
        }
        if (eventMapper.selectByEventId(request.getEventId()) != null) {
            return null;
        }
        LogisticsPrintTaskStatusEnum next = parseRemoteStatus(request.getStatus(), request.getMessage());
        LogisticsPrintTaskStatusEnum current = LogisticsPrintTaskStatusEnum.valueOf(task.getStatus());
        if (!LogisticsPrintTaskStateMachine.canTransition(current, next)) {
            throw exception(LOGISTICS_PRINT_TASK_INVALID_STATE);
        }
        String safeMessage = sanitizeErrorMessage(request.getMessage());
        PrintBridgeStatusReqVO safeRequest = new PrintBridgeStatusReqVO().setEvent(request.getEvent())
                .setEventId(request.getEventId()).setJobId(request.getJobId()).setStatus(request.getStatus())
                .setMessage(safeMessage).setOccurredAt(request.getOccurredAt());
        TradeLogisticsPrintEventDO event = new TradeLogisticsPrintEventDO().setEventId(request.getEventId())
                .setTaskId(task.getId()).setDeviceId(device.getId()).setJobId(task.getJobId())
                .setEventType(request.getEvent()).setStatus(request.getStatus()).setMessage(safeMessage)
                .setEventTime(request.getOccurredAt() == null ? LocalDateTime.now()
                        : request.getOccurredAt().atZoneSameInstant(ZoneId.systemDefault()).toLocalDateTime())
                .setRawPayload(JsonUtils.toJsonString(safeRequest));
        try {
            eventMapper.insert(event);
        } catch (DuplicateKeyException ignored) {
            return null;
        }
        LocalDateTime now = LocalDateTime.now();
        task.setStatus(next.name()).setLastError(next == LogisticsPrintTaskStatusEnum.FAILED ? safeMessage : null);
        if (next == LogisticsPrintTaskStatusEnum.ACCEPTED) {
            task.setAcceptedTime(now).setLeaseExpireTime(null);
        } else if (next == LogisticsPrintTaskStatusEnum.SUCCESS || next == LogisticsPrintTaskStatusEnum.FAILED) {
            task.setCompletedTime(now).setLeaseExpireTime(null);
        }
        taskMapper.updateById(task);
        if (next == LogisticsPrintTaskStatusEnum.FAILED && isDownloadFailure(safeMessage)) {
            createAutomaticDownloadRetry(task);
        }
        return task;
    }

    private void createAutomaticDownloadRetry(TradeLogisticsPrintTaskDO failedTask) {
        int retryCount = failedTask.getAutoRetryCount() == null ? 0 : failedTask.getAutoRetryCount();
        if (retryCount >= MAX_AUTOMATIC_DOWNLOAD_RETRIES
                || taskMapper.selectByRetryOfTaskId(failedTask.getId()) != null) {
            return;
        }
        TradeLogisticsPrintTaskDO retryTask = new TradeLogisticsPrintTaskDO()
                .setMerchantId(failedTask.getMerchantId())
                .setRequestId("REQ-" + cn.hutool.core.util.IdUtil.fastSimpleUUID())
                .setJobId("JOB-" + cn.hutool.core.util.IdUtil.fastSimpleUUID())
                .setOrderId(failedTask.getOrderId()).setWaybillId(failedTask.getWaybillId())
                .setDeviceId(failedTask.getDeviceId()).setStatus(LogisticsPrintTaskStatusEnum.PENDING.name())
                .setFormat(failedTask.getFormat()).setLabelFileId(failedTask.getLabelFileId())
                .setLabelUrl(failedTask.getLabelUrl()).setChecksum(failedTask.getChecksum())
                .setPaperWidthMm(failedTask.getPaperWidthMm()).setPaperHeightMm(failedTask.getPaperHeightMm())
                .setDpi(failedTask.getDpi()).setCopies(failedTask.getCopies())
                .setTestFlag(failedTask.getTestFlag()).setAutoRetryCount(retryCount + 1)
                .setRetryOfTaskId(failedTask.getId());
        taskMapper.insert(retryTask);
    }

    private static boolean isDownloadFailure(String message) {
        return message != null && message.toLowerCase(Locale.ROOT).startsWith("download failed");
    }

    private static String sanitizeErrorMessage(String message) {
        return message == null ? null : URL_WITH_QUERY.matcher(message).replaceAll("$1?[query redacted]");
    }

    private void deliver(TradeLogisticsWaybillDO waybill) {
        if (waybill == null) {
            throw exception(LOGISTICS_WAYBILL_NOT_EXISTS);
        }
        if (!LogisticsWaybillStatusEnum.CREATED.name().equals(waybill.getStatus())
                || StrUtil.equals(waybill.getDeliveryStatus(), "DELIVERED")) {
            return;
        }
        orderUpdateService.deliveryOrder(new TradeOrderDeliveryReqVO().setId(waybill.getOrderId())
                .setSubOrderId(waybill.getSubOrderId())
                .setLogisticsId(waybill.getLogisticsId()).setLogisticsNo(waybill.getWaybillNo()));
        waybillMapper.updateById(new TradeLogisticsWaybillDO().setId(waybill.getId())
                .setDeliveryStatus("DELIVERED").setDeliveredTime(LocalDateTime.now()));
    }

    @Override
    public int compensateDeliveredOrders() {
        int count = 0;
        for (TradeLogisticsPrintTaskDO task : taskMapper.selectListByStatus(LogisticsPrintTaskStatusEnum.SUCCESS.name())) {
            try {
                Boolean delivered = inTransaction(() -> compensateDeliveredOrder(task));
                if (Boolean.TRUE.equals(delivered)) {
                    count++;
                }
            } catch (RuntimeException exception) {
                log.error("[compensateDeliveredOrders][补偿发货失败，taskId={}]", task.getId(), exception);
            }
        }
        return count;
    }

    private boolean compensateDeliveredOrder(TradeLogisticsPrintTaskDO task) {
        if (Boolean.TRUE.equals(task.getTestFlag())) {
            return false;
        }
        TradeOrderDO order = orderMapper.selectByIdForUpdate(task.getOrderId());
        TradeLogisticsWaybillDO waybill = waybillMapper.selectByIdForUpdate(task.getWaybillId());
        if (waybill == null || !LogisticsWaybillStatusEnum.CREATED.name().equals(waybill.getStatus())
                || "DELIVERED".equals(waybill.getDeliveryStatus())) {
            return false;
        }
        Integer status = order == null ? null : order.getStatus();
        String logisticsNo = order == null ? null : order.getLogisticsNo();
        LocalDateTime deliveredAt = order == null ? null : order.getDeliveryTime();
        if (waybill.getSubOrderId() != null) {
            TradeOrderSubDO subOrder = subOrderMapper.selectByIdAndMerchantId(waybill.getSubOrderId(), waybill.getMerchantId());
            if (subOrder == null || !Objects.equals(subOrder.getOrderId(), waybill.getOrderId())) {
                throw exception(LOGISTICS_WAYBILL_NOT_EXISTS);
            }
            status = subOrder.getStatus();
            logisticsNo = subOrder.getLogisticsNo();
            deliveredAt = subOrder.getDeliveryTime();
        }
        if (TradeOrderStatusEnum.isDelivered(status) || deliveredAt != null) {
            if (waybill.getWaybillNo().equals(logisticsNo)) {
                waybillMapper.updateById(new TradeLogisticsWaybillDO().setId(waybill.getId())
                        .setDeliveryStatus("DELIVERED").setDeliveredTime(deliveredAt));
                return true;
            }
            waybillMapper.updateById(new TradeLogisticsWaybillDO().setId(waybill.getId())
                    .setDeliveryStatus("CONFLICT").setErrorCode("DELIVERY_CONFLICT")
                    .setErrorMessage("订单已使用其他运单号发货，需人工处理"));
            return false;
        }
        deliver(waybill);
        return true;
    }

    private static LogisticsPrintTaskStatusEnum parseRemoteStatus(String status, String message) {
        if (StrUtil.isBlank(status)) {
            throw exception(LOGISTICS_PRINT_TASK_INVALID_STATE);
        }
        return switch (status.toLowerCase(Locale.ROOT)) {
            case "accepted", "queued", "submitted" -> LogisticsPrintTaskStatusEnum.ACCEPTED;
            case "success" -> StrUtil.equalsIgnoreCase(StrUtil.trim(message), SUBMITTED_TO_SYSTEM_PRINT_QUEUE)
                    ? LogisticsPrintTaskStatusEnum.ACCEPTED : LogisticsPrintTaskStatusEnum.SUCCESS;
            case "failed" -> LogisticsPrintTaskStatusEnum.FAILED;
            case "unknown" -> LogisticsPrintTaskStatusEnum.UNKNOWN;
            default -> throw exception(LOGISTICS_PRINT_TASK_INVALID_STATE);
        };
    }

    private static void validateTemporaryHttpsUrl(String url) {
        try {
            URI uri = URI.create(url);
            String query = StrUtil.blankToDefault(uri.getRawQuery(), "").toLowerCase(Locale.ROOT);
            if (!"https".equalsIgnoreCase(uri.getScheme()) || StrUtil.isBlank(uri.getHost())
                    || !query.contains("signature") || !query.contains("expires")) {
                throw exception(LOGISTICS_PRIVATE_STORAGE_REQUIRED);
            }
        } catch (IllegalArgumentException exception) {
            throw exception(LOGISTICS_PRIVATE_STORAGE_REQUIRED);
        }
    }

    private <T> T inTransaction(Supplier<T> supplier) {
        if (transactionManager == null) { // 仅供无 Spring 容器的单元测试使用
            return supplier.get();
        }
        return new TransactionTemplate(transactionManager).execute(status -> supplier.get());
    }
}
