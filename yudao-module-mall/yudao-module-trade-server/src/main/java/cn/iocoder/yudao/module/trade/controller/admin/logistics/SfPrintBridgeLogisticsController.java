package cn.iocoder.yudao.module.trade.controller.admin.logistics;

import cn.iocoder.yudao.framework.apilog.core.annotation.ApiAccessLog;
import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.module.trade.controller.admin.logistics.vo.*;
import cn.iocoder.yudao.module.trade.service.logistics.LogisticsManagementService;
import cn.iocoder.yudao.module.trade.service.logistics.LogisticsWaybillService;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderSubDO;
import cn.iocoder.yudao.module.trade.dal.mysql.order.TradeOrderSubMapper;
import cn.iocoder.yudao.module.trade.enums.order.TradeOrderStatusEnum;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.List;

import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;

@Tag(name = "管理后台 - 顺丰直连打单")
@RestController
@RequestMapping("/trade/logistics/sf")
public class SfPrintBridgeLogisticsController {

    @Resource private LogisticsManagementService managementService;
    @Resource private LogisticsWaybillService waybillService;
    @Resource private TradeOrderSubMapper orderSubMapper;

    @GetMapping("/accounts")
    @PreAuthorize("@ss.hasPermission('trade:logistics:sf-account:query')")
    public CommonResult<List<SfLogisticsAccountRespVO>> getAccounts() {
        return success(managementService.getAccounts());
    }

    @PostMapping("/accounts")
    @ApiAccessLog(requestEnable = false)
    @PreAuthorize("@ss.hasPermission('trade:logistics:sf-account:update')")
    public CommonResult<Long> saveAccount(@Valid @RequestBody SfLogisticsAccountSaveReqVO request) {
        return success(managementService.saveAccount(request));
    }

    @GetMapping("/devices")
    @PreAuthorize("@ss.hasPermission('trade:logistics:device:query')")
    public CommonResult<List<LogisticsPrintDeviceRespVO>> getDevices() {
        return success(managementService.getDevices());
    }

    @PostMapping("/devices/enroll")
    @ApiAccessLog(requestEnable = false)
    @PreAuthorize("@ss.hasPermission('trade:logistics:device:update')")
    public CommonResult<LogisticsPrintDeviceRespVO> enrollDevice(HttpServletResponse response,
                                                                  @Valid @RequestBody(required = false)
                                                                  LogisticsPrintDeviceEnrollReqVO request) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        return success(managementService.enrollDevice(request == null ? null : request.getMerchantId()));
    }

    public CommonResult<LogisticsPrintDeviceRespVO> enrollDevice(HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        return success(managementService.enrollDevice());
    }

    @GetMapping("/devices/print-options")
    @PreAuthorize("@ss.hasAnyPermissions('trade:logistics:sf-waybill:create', 'trade:order:update')")
    public CommonResult<List<LogisticsPrintDeviceOptionRespVO>> getPrintDeviceOptions() {
        return success(waybillService.getPrintDeviceOptions());
    }

    @PostMapping("/devices/{id}/test-print")
    @PreAuthorize("@ss.hasPermission('trade:logistics:device:update')")
    public CommonResult<LogisticsPrintTaskRespVO> testPrint(@PathVariable("id") Long id,
                                                            @Valid @RequestBody LogisticsDiagnosticPayloadReqVO request) {
        return success(managementService.createTestPrint(id, request.getPaperWidthMm(),
                request.getPaperHeightMm()));
    }

    @PostMapping("/waybills/create")
    @PreAuthorize("@ss.hasAnyPermissions('trade:logistics:sf-waybill:create', 'trade:order:update')")
    public CommonResult<LogisticsWaybillRespVO> createWaybill(
            @Valid @RequestBody LogisticsWaybillCreateReqVO request) {
        return success(waybillService.createWaybill(request));
    }

    @PostMapping("/waybills/order-create")
    @PreAuthorize("@ss.hasAnyPermissions('trade:logistics:sf-waybill:create', 'trade:order:update')")
    public CommonResult<List<LogisticsWaybillRespVO>> createOrderWaybills(
            @Valid @RequestBody LogisticsWaybillOrderCreateReqVO request) {
        return success(createOrderWaybills(request.getOrderId(), null, request.getDeviceId(),
                request.getMerchantId(), request.getShippingCardId()));
    }

    @PostMapping("/waybills/batch-create")
    @PreAuthorize("@ss.hasPermission('trade:logistics:sf-waybill:create')")
    public CommonResult<List<LogisticsWaybillRespVO>> batchCreateWaybill(
            @Valid @RequestBody LogisticsWaybillBatchCreateReqVO request) {
        List<LogisticsWaybillRespVO> result = new ArrayList<>();
        for (Long orderId : request.getOrderIds().stream().distinct().toList()) {
            result.addAll(createOrderWaybills(orderId, request.getAccountId(), request.getDeviceId(),
                    request.getMerchantId(), request.getShippingCardId()));
        }
        return success(result);
    }

    private List<LogisticsWaybillRespVO> createOrderWaybills(Long orderId, Long accountId, Long deviceId,
                                                         Long merchantId, Long shippingCardId) {
        if (merchantId == null || shippingCardId == null) {
            throw new IllegalArgumentException("请选择商家和发货档案，不能整单打单");
        }
        List<TradeOrderSubDO> subOrders = orderSubMapper.selectListByOrderId(orderId);
        if (subOrders.isEmpty()) {
            return List.of(new LogisticsWaybillRespVO().setOrderId(orderId).setStatus("FAILED")
                    .setErrorCode("SUB_ORDER_NOT_EXISTS").setErrorMessage("订单没有可发货的商家子订单"));
        }
        List<TradeOrderSubDO> undeliveredSubOrders = subOrders.stream()
                .filter(item -> TradeOrderStatusEnum.isUndelivered(item.getStatus()))
                .filter(item -> merchantId.equals(item.getMerchantId()))
                .filter(item -> shippingCardId.equals(item.getShippingCardId())).toList();
        if (undeliveredSubOrders.isEmpty()) {
            return List.of(new LogisticsWaybillRespVO().setOrderId(orderId).setStatus("FAILED")
                    .setErrorCode("NO_UNDELIVERED_SUB_ORDER").setErrorMessage("订单没有符合当前筛选条件的待发货履约单"));
        }
        List<LogisticsWaybillRespVO> result = new ArrayList<>();
        for (TradeOrderSubDO subOrder : undeliveredSubOrders) {
            try {
                result.add(waybillService.createWaybill(new LogisticsWaybillCreateReqVO().setOrderId(orderId)
                        .setSubOrderId(subOrder.getId()).setAccountId(accountId).setDeviceId(deviceId)));
            } catch (ServiceException exception) {
                result.add(new LogisticsWaybillRespVO().setOrderId(orderId).setSubOrderId(subOrder.getId())
                        .setMerchantId(subOrder.getMerchantId()).setMerchantName(subOrder.getMerchantName())
                        .setShippingCardId(subOrder.getShippingCardId()).setShippingCardName(subOrder.getShippingCardName())
                        .setSenderCity(subOrder.getSenderCity())
                        .setDeviceId(deviceId)
                        .setStatus("FAILED")
                        .setErrorCode(String.valueOf(exception.getCode())).setErrorMessage(exception.getMessage()));
            }
        }
        return result;
    }

    @GetMapping("/waybills")
    @PreAuthorize("@ss.hasPermission('trade:logistics:sf-waybill:query')")
    public CommonResult<List<LogisticsWaybillRespVO>> getWaybills(
            @RequestParam(value = "orderId", required = false) Long orderId) {
        return success(waybillService.getWaybills(orderId));
    }

    @GetMapping("/waybills/{id}")
    @PreAuthorize("@ss.hasPermission('trade:logistics:sf-waybill:query')")
    public CommonResult<LogisticsWaybillRespVO> getWaybill(@PathVariable("id") Long id) {
        return success(waybillService.getWaybill(id));
    }

    @PostMapping("/waybills/{id}/cancel")
    @PreAuthorize("@ss.hasPermission('trade:logistics:sf-waybill:cancel')")
    public CommonResult<Boolean> cancelWaybill(@PathVariable("id") Long id) {
        waybillService.cancelWaybill(id);
        return success(true);
    }

    @PostMapping("/waybills/{id}/reprint")
    @PreAuthorize("@ss.hasPermission('trade:logistics:sf-waybill:reprint')")
    public CommonResult<LogisticsWaybillRespVO> reprint(@PathVariable("id") Long id,
                                                        @RequestParam(required = false) Long deviceId) {
        return success(waybillService.reprint(id, deviceId));
    }

    @GetMapping("/print-tasks")
    @PreAuthorize("@ss.hasPermission('trade:logistics:print-task:query')")
    public CommonResult<List<LogisticsPrintTaskRespVO>> getPrintTasks() {
        return success(waybillService.getPrintTasks());
    }

    @GetMapping("/waybills/{id}/trace")
    @PreAuthorize("@ss.hasPermission('trade:logistics:sf-trace:query')")
    public CommonResult<List<LogisticsTraceRespVO>> getTrace(@PathVariable("id") Long id) {
        return success(waybillService.getTrace(id));
    }

    @PostMapping("/waybills/{id}/trace/sync")
    @PreAuthorize("@ss.hasPermission('trade:logistics:sf-trace:sync')")
    public CommonResult<List<LogisticsTraceRespVO>> syncTrace(@PathVariable("id") Long id) {
        return success(waybillService.syncTrace(id));
    }
}
