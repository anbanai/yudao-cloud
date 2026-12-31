package cn.iocoder.yudao.module.trade.controller.admin.aftersale;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.framework.ip.core.utils.AreaUtils;
import cn.iocoder.yudao.framework.security.core.service.SecurityFrameworkService;
import cn.iocoder.yudao.module.member.api.user.MemberUserApi;
import cn.iocoder.yudao.module.member.api.user.dto.MemberUserRespDTO;
import cn.iocoder.yudao.module.pay.api.notify.dto.PayRefundNotifyReqDTO;
import cn.iocoder.yudao.module.pay.api.refund.PayRefundApi;
import cn.iocoder.yudao.module.pay.api.refund.dto.PayRefundRespDTO;
import cn.iocoder.yudao.module.trade.enums.aftersale.AfterSaleStatusEnum;
import cn.iocoder.yudao.module.trade.controller.admin.aftersale.vo.*;
import cn.iocoder.yudao.module.trade.convert.aftersale.AfterSaleConvert;
import cn.iocoder.yudao.module.trade.dal.dataobject.aftersale.AfterSaleDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.aftersale.AfterSaleLogDO;
import cn.iocoder.yudao.module.trade.controller.app.aftersale.vo.AppReturnShipmentRespVO;
import cn.iocoder.yudao.module.trade.dal.dataobject.aftersale.AfterSaleReturnShipmentDO;
import cn.iocoder.yudao.module.trade.service.aftersale.AfterSaleReturnShipmentService;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderItemDO;
import cn.iocoder.yudao.module.trade.service.aftersale.AfterSaleLogService;
import cn.iocoder.yudao.module.trade.service.delivery.DeliveryExpressService;
import cn.iocoder.yudao.module.trade.service.aftersale.AfterSaleService;
import cn.iocoder.yudao.module.trade.service.order.TradeOrderQueryService;
import cn.iocoder.yudao.module.trade.service.order.TradeOrderUpdateService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import jakarta.annotation.Resource;
import jakarta.annotation.security.PermitAll;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;

import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;
import static cn.iocoder.yudao.framework.common.util.collection.CollectionUtils.convertSet;
import static cn.iocoder.yudao.framework.common.util.servlet.ServletUtils.getClientIP;
import static cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils.getLoginUserId;

@Tag(name = "管理后台 - 售后订单")
@RestController
@RequestMapping("/trade/after-sale")
@Validated
@Slf4j
public class AfterSaleController {

    @Resource
    private AfterSaleService afterSaleService;
    @Resource
    private PayRefundApi payRefundApi;
    @Resource
    private TradeOrderQueryService tradeOrderQueryService;
    @Resource
    private TradeOrderUpdateService tradeOrderUpdateService;
    @Resource
    private AfterSaleLogService afterSaleLogService;
    @Resource
    private MemberUserApi memberUserApi;
    @Resource
    private AfterSaleReturnShipmentService returnShipmentService;

    @Resource
    private DeliveryExpressService deliveryExpressService;
    @Resource
    private SecurityFrameworkService securityFrameworkService;

    @GetMapping("/page")
    @Operation(summary = "获得售后订单分页")
    @PreAuthorize("@ss.hasPermission('trade:after-sale:query')")
    public CommonResult<PageResult<AfterSaleRespPageItemVO>> getAfterSalePage(@Valid AfterSalePageReqVO pageVO) {
        // 查询售后
        PageResult<AfterSaleDO> pageResult = afterSaleService.getAfterSalePage(pageVO);
        if (CollUtil.isEmpty(pageResult.getList())) {
            return success(PageResult.empty());
        }

        // 查询会员
        Map<Long, MemberUserRespDTO> memberUsers = memberUserApi.getUserMap(
                convertSet(pageResult.getList(), AfterSaleDO::getUserId));
        return success(AfterSaleConvert.INSTANCE.convertPage(pageResult, memberUsers));
    }

    @GetMapping("/get-detail")
    @Operation(summary = "获得售后订单详情")
    @Parameter(name = "id", description = "售后编号", required = true, example = "1")
    @PreAuthorize("@ss.hasPermission('trade:after-sale:query')")
    public CommonResult<AfterSaleDetailRespVO> getOrderDetail(@RequestParam("id") Long id) {
        // 查询订单
        AfterSaleDO afterSale = afterSaleService.getAfterSale(id);
        if (afterSale == null) {
            return success(null);
        }

        // 查询订单
        TradeOrderDO order = tradeOrderQueryService.getAdminOrderIncludingDeleted(afterSale.getOrderId());
        // 查询订单项
        TradeOrderItemDO orderItem = tradeOrderQueryService.getOrderItem(afterSale.getOrderItemId());
        // 拼接数据
        List<AfterSaleLogDO> logs = afterSaleLogService.getAfterSaleLogList(afterSale.getId());
        AfterSaleDetailRespVO detail = AfterSaleConvert.INSTANCE.convert(afterSale, order, orderItem, logs);
        var originalOrder = detail.getOrder();
        if (originalOrder != null) {
            originalOrder.setShipment(tradeOrderQueryService.getAfterSaleOrderShipment(order, orderItem, false));
            if (securityFrameworkService.hasPermission("trade:order:query")) {
                originalOrder.setReceiverName(order.getReceiverName());
                originalOrder.setReceiverMobile(order.getReceiverMobile());
                originalOrder.setReceiverAreaName(AreaUtils.format(order.getReceiverAreaId()));
                originalOrder.setReceiverDetailAddress(order.getReceiverDetailAddress());
            }
        }
        if (afterSale.getLogisticsId() != null) {
            var express = deliveryExpressService.getDeliveryExpress(afterSale.getLogisticsId());
            if (express != null) detail.setLogisticsName(express.getName());
        }
        if (afterSale.getExchangeLogisticsId() != null) {
            var express = deliveryExpressService.getDeliveryExpress(afterSale.getExchangeLogisticsId());
            if (express != null) detail.setExchangeLogisticsName(express.getName());
        }
        if (AfterSaleStatusEnum.WAIT_REFUND.getStatus().equals(afterSale.getStatus()) && afterSale.getPayRefundId() != null) {
            PayRefundRespDTO refund = payRefundApi.getRefund(afterSale.getPayRefundId()).getCheckedData();
            detail.setPayRefundStatus(refund == null ? null : refund.getStatus());
        }
        return success(detail);
    }

    @GetMapping("/{id}/order-shipment")
    @Operation(summary = "查询售后商品所属的原订单包裹及最新物流状态")
    @PreAuthorize("@ss.hasPermission('trade:after-sale:query')")
    public CommonResult<AfterSaleOrderShipmentRespVO> getOrderShipment(@PathVariable("id") Long id) {
        AfterSaleDO afterSale = afterSaleService.getAfterSale(id);
        if (afterSale == null) {
            return success(null);
        }
        TradeOrderDO order = tradeOrderQueryService.getAdminOrderIncludingDeleted(afterSale.getOrderId());
        TradeOrderItemDO item = tradeOrderQueryService.getOrderItem(afterSale.getOrderItemId());
        return success(tradeOrderQueryService.getAfterSaleOrderShipment(order, item, true));
    }

    @PutMapping("/agree")
    @Operation(summary = "同意售后")
    @Parameter(name = "id", description = "售后编号", required = true, example = "1")
    @PreAuthorize("@ss.hasPermission('trade:after-sale:agree')")
    public CommonResult<Boolean> agreeAfterSale(@RequestParam("id") Long id) {
        afterSaleService.agreeAfterSale(getLoginUserId(), id);
        return success(true);
    }

    @PutMapping("/disagree")
    @Operation(summary = "拒绝售后")
    @PreAuthorize("@ss.hasPermission('trade:after-sale:disagree')")
    public CommonResult<Boolean> disagreeAfterSale(@Valid @RequestBody AfterSaleDisagreeReqVO confirmReqVO) {
        afterSaleService.disagreeAfterSale(getLoginUserId(), confirmReqVO);
        return success(true);
    }

    @PutMapping("/receive")
    @Operation(summary = "确认收货")
    @Parameter(name = "id", description = "售后编号", required = true, example = "1")
    @PreAuthorize("@ss.hasPermission('trade:after-sale:receive')")
    public CommonResult<Boolean> receiveAfterSale(@RequestParam("id") Long id) {
        afterSaleService.receiveAfterSale(getLoginUserId(), id);
        return success(true);
    }

    @PutMapping("/exchange-shipment")
    @Operation(summary = "登记换货替换品运单")
    @PreAuthorize("@ss.hasPermission('trade:after-sale:receive')")
    public CommonResult<Boolean> registerExchangeShipment(@Valid @RequestBody AfterSaleExchangeShipmentReqVO reqVO) {
        afterSaleService.registerExchangeShipment(getLoginUserId(), reqVO.getId(), reqVO.getLogisticsId(),
                reqVO.getLogisticsNo(), null);
        return success(true);
    }

    @PutMapping("/refuse")
    @Operation(summary = "拒绝收货")
    @Parameter(name = "id", description = "售后编号", required = true, example = "1")
    @PreAuthorize("@ss.hasPermission('trade:after-sale:receive')")
    public CommonResult<Boolean> refuseAfterSale(@Valid AfterSaleRefuseReqVO refuseReqVO) {
        afterSaleService.refuseAfterSale(getLoginUserId(), refuseReqVO);
        return success(true);
    }

    @PutMapping("/refund")
    @Operation(summary = "确认退款")
    @Parameter(name = "id", description = "售后编号", required = true, example = "1")
    @PreAuthorize("@ss.hasPermission('trade:after-sale:refund')")
    public CommonResult<Boolean> refundAfterSale(@RequestParam("id") Long id) {
        afterSaleService.refundAfterSale(getLoginUserId(), getClientIP(), id);
        return success(true);
    }

    @PostMapping("/update-refunded")
    @Operation(summary = "更新售后订单为已退款") // 由 pay-module 支付服务，进行回调，可见 PayNotifyJob
    @PermitAll // 无需登录，安全由 AfterSaleService 内部校验实现
    public CommonResult<Boolean> updateAfterSaleRefunded(@RequestBody PayRefundNotifyReqDTO notifyReqDTO) {
        log.info("[updateAfterRefund][notifyReqDTO({})]", notifyReqDTO);
        if (StrUtil.startWithAny(notifyReqDTO.getMerchantRefundId(), "order-")) {
            String orderRef = StrUtil.subAfter(notifyReqDTO.getMerchantRefundId(), "order-", true);
            Long orderId = Long.parseLong(StrUtil.subBefore(orderRef, "-", false));
            tradeOrderUpdateService.updatePaidOrderRefunded(orderId, notifyReqDTO.getPayRefundId());
        } else {
            afterSaleService.updateAfterSaleRefunded(
                    Long.parseLong(StrUtil.subBefore(notifyReqDTO.getMerchantRefundId(), "-retry-", false)),
                    Long.parseLong(notifyReqDTO.getMerchantOrderId()),
                    notifyReqDTO.getPayRefundId());
        }
        return success(true);
    }

    @GetMapping("/{id}/return-shipment")
    @Operation(summary = "获得售后逆向物流")
    @PreAuthorize("@ss.hasPermission('trade:after-sale:return-shipment:query')")
    public CommonResult<AppReturnShipmentRespVO> getReturnShipment(@PathVariable("id") Long id) {
        return success(toReturnShipmentResp(returnShipmentService.getAdminShipment(id),
                returnShipmentService.getAdminTraces(id)));
    }

    @GetMapping("/{id}/return-shipment/traces")
    @Operation(summary = "获得售后逆向物流轨迹")
    @PreAuthorize("@ss.hasPermission('trade:after-sale:return-shipment:query')")
    public CommonResult<List<AppReturnShipmentRespVO.Trace>> getReturnShipmentTraces(@PathVariable("id") Long id) {
        var result = returnShipmentService.refreshAdminTraces(id);
        var response = success(result.traces().stream().map(trace -> {
            AppReturnShipmentRespVO.Trace item = new AppReturnShipmentRespVO.Trace();
            item.setStatus(trace.getStatus()).setDescription(trace.getDescription()).setLocation(trace.getLocation())
                    .setOccurredTime(trace.getOccurredTime());
            return item;
        }).toList());
        if (result.emptyReason() != null) response.setMsg(result.emptyReason());
        return response;
    }

    @PostMapping("/{id}/return-shipment/retry")
    @Operation(summary = "重试创建售后逆向物流")
    @PreAuthorize("@ss.hasPermission('trade:after-sale:return-shipment:retry')")
    public CommonResult<Boolean> retryReturnShipment(@PathVariable("id") Long id) {
        returnShipmentService.retry(id);
        return success(true);
    }

    @PostMapping("/{id}/return-shipment/cancel")
    @Operation(summary = "取消售后逆向物流")
    @PreAuthorize("@ss.hasPermission('trade:after-sale:return-shipment:cancel')")
    public CommonResult<Boolean> cancelReturnShipment(@PathVariable("id") Long id) {
        returnShipmentService.cancelAdmin(id);
        return success(true);
    }

    @PostMapping("/{id}/return-shipment/manual")
    @Operation(summary = "人工补录售后物流")
    @PreAuthorize("@ss.hasPermission('trade:after-sale:return-shipment:manual')")
    public CommonResult<Boolean> manualReturnShipment(@PathVariable("id") Long id,
                                                       @Valid @RequestBody AfterSaleReturnShipmentManualReqVO request) {
        returnShipmentService.manualDelivery(getLoginUserId(), id, request);
        return success(true);
    }

    private AppReturnShipmentRespVO toReturnShipmentResp(AfterSaleReturnShipmentDO shipment,
                                                          List<cn.iocoder.yudao.module.trade.dal.dataobject.aftersale.AfterSaleReturnTraceDO> traces) {
        if (shipment == null) return null;
        AppReturnShipmentRespVO response = cn.iocoder.yudao.framework.common.util.object.BeanUtils.toBean(
                shipment, AppReturnShipmentRespVO.class);
        response.setPickupContactName(shipment.getPickupName());
        response.setPickupContactMobile(shipment.getPickupMobile());
        response.setReturnAddress(shipment.getWarehouseAddress());
        if (shipment.statusEnum() != null) response.setStatusName(shipment.statusEnum().getName());
        if (shipment.feePayerEnum() != null) response.setFeePayerName(shipment.feePayerEnum().getName());
        response.setTraces(traces.stream().map(trace -> {
            AppReturnShipmentRespVO.Trace item = new AppReturnShipmentRespVO.Trace();
            item.setStatus(trace.getStatus()).setDescription(trace.getDescription()).setLocation(trace.getLocation())
                    .setOccurredTime(trace.getOccurredTime());
            return item;
        }).toList());
        return response;
    }

}
