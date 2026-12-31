package cn.iocoder.yudao.module.trade.controller.admin.order;

import cn.hutool.core.collection.CollUtil;
import cn.iocoder.yudao.framework.apilog.core.annotation.ApiAccessLog;
import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.framework.common.util.object.BeanUtils;
import cn.iocoder.yudao.framework.excel.core.util.ExcelUtils;
import cn.iocoder.yudao.module.member.api.user.MemberUserApi;
import cn.iocoder.yudao.module.member.api.user.dto.MemberUserRespDTO;
import cn.iocoder.yudao.module.trade.controller.admin.order.vo.*;
import cn.iocoder.yudao.module.trade.convert.order.TradeOrderConvert;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderItemDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderLogDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeWechatShippingTaskDO;
import cn.iocoder.yudao.module.trade.service.aftersale.AfterSalePeriod;
import cn.iocoder.yudao.module.trade.service.order.TradeWechatShippingService;
import cn.iocoder.yudao.module.trade.service.order.TradeOrderLogService;
import cn.iocoder.yudao.module.trade.service.order.TradeOrderQueryService;
import cn.iocoder.yudao.module.trade.service.order.TradeOrderReshipmentService;
import cn.iocoder.yudao.module.trade.service.order.TradeOrderUpdateService;
import cn.iocoder.yudao.module.trade.service.logistics.LogisticsWaybillService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import cn.iocoder.yudao.module.trade.enums.order.TradeOrderStatusEnum;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;
import static cn.iocoder.yudao.framework.common.util.collection.CollectionUtils.convertList;
import static cn.iocoder.yudao.framework.common.util.collection.CollectionUtils.convertSet;
import static cn.iocoder.yudao.framework.web.core.util.WebFrameworkUtils.getLoginUserId;
import static cn.iocoder.yudao.framework.apilog.core.enums.OperateTypeEnum.EXPORT;
import static cn.iocoder.yudao.framework.common.util.servlet.ServletUtils.getClientIP;

@Tag(name = "管理后台 - 交易订单")
@RestController
@RequestMapping("/trade/order")
@Validated
@Slf4j
public class TradeOrderController {

    @Resource
    private TradeOrderUpdateService tradeOrderUpdateService;
    @Resource
    private LogisticsWaybillService logisticsWaybillService;
    @Resource
    private TradeOrderQueryService tradeOrderQueryService;
    @Resource
    private TradeOrderReshipmentService reshipmentService;
    @Resource
    private TradeWechatShippingService tradeWechatShippingService;
    @Resource
    private TradeOrderLogService tradeOrderLogService;

    @Resource
    private MemberUserApi memberUserApi;

    @GetMapping("/filter-options")
    @Operation(summary = "获得订单履约筛选选项")
    @PreAuthorize("@ss.hasPermission('trade:order:query')")
    public CommonResult<TradeOrderFilterOptionsRespVO> getOrderFilterOptions(
            @RequestParam(value = "merchantId", required = false) Long merchantId) {
        return success(tradeOrderQueryService.getOrderFilterOptions(merchantId));
    }

    @GetMapping("/page")
    @Operation(summary = "获得交易订单分页")
    @PreAuthorize("@ss.hasPermission('trade:order:query')")
    public CommonResult<PageResult<TradeOrderPageItemRespVO>> getOrderPage(TradeOrderPageReqVO reqVO) {
        // 查询订单
        PageResult<TradeOrderDO> pageResult = tradeOrderQueryService.getOrderPage(reqVO);
        if (CollUtil.isEmpty(pageResult.getList())) {
            return success(PageResult.empty());
        }

        // 查询用户信息
        Set<Long> userIds = CollUtil.unionDistinct(convertList(pageResult.getList(), TradeOrderDO::getUserId),
                convertList(pageResult.getList(), TradeOrderDO::getBrokerageUserId, Objects::nonNull));
        Map<Long, MemberUserRespDTO> userMap = memberUserApi.getUserMap(userIds);
        // 查询订单项
        Set<Long> orderIds = convertSet(pageResult.getList(), TradeOrderDO::getId);
        List<TradeOrderItemDO> orderItems = tradeOrderQueryService.getOrderItemListByOrderId(orderIds);
        if (TradeOrderStatusEnum.isUndelivered(reqVO.getStatus())) {
            orderItems = orderItems.stream().filter(TradeOrderItemDO::isPendingShipmentItem).toList();
        }
        // 最终组合
        var subOrders = tradeOrderQueryService.getOrderSubListByOrderIds(orderIds);
        PageResult<TradeOrderPageItemRespVO> result = TradeOrderConvert.INSTANCE.convertPage(pageResult, orderItems,
                subOrders, userMap);
        var editable = tradeOrderUpdateService.getEditableMerchantRemarkSubOrderIds(pageResult.getList(), subOrders);
        result.getList().forEach(row -> row.getSubOrders().forEach(
                sub -> sub.setMerchantRemarkEditable(editable.contains(sub.getId()))));
        Set<Long> sfWaybillOrderIds = logisticsWaybillService.getOrderIdsWithSfWaybills(orderIds);
        result.getList().forEach(row -> row.setSfWaybillAvailable(sfWaybillOrderIds.contains(row.getId())));
        Map<Long, Integer> combinationStatuses = tradeOrderQueryService.getCombinationStatuses(pageResult.getList());
        result.getList().forEach(row -> row.setCombinationStatus(combinationStatuses.get(row.getId())));
        return success(result);
    }

    @GetMapping("/summary")
    @Operation(summary = "获得交易订单统计")
    @PreAuthorize("@ss.hasPermission('trade:order:query')")
    public CommonResult<TradeOrderSummaryRespVO> getOrderSummary(TradeOrderPageReqVO reqVO) {
        return success(tradeOrderQueryService.getOrderSummary(reqVO));
    }

    @GetMapping("/export-excel")
    @Operation(summary = "导出交易订单")
    @PreAuthorize("@ss.hasPermission('trade:order:export')")
    @ApiAccessLog(operateType = EXPORT)
    public void exportOrderExcel(@ModelAttribute TradeOrderPageReqVO reqVO,
                                 HttpServletResponse response) throws IOException {
        reqVO.setPageNo(1);
        reqVO.setPageSize(-1);
        List<TradeOrderDO> orders = tradeOrderQueryService.getOrderPage(reqVO).getList();
        List<TradeOrderExcelVO> data;
        if (CollUtil.isEmpty(orders)) {
            data = List.of();
        } else {
            Set<Long> orderIds = convertSet(orders, TradeOrderDO::getId);
            List<TradeOrderItemDO> orderItems = tradeOrderQueryService.getOrderItemListByOrderId(orderIds);
            var subOrders = tradeOrderQueryService.getOrderSubListByOrderIds(orderIds);
            data = TradeOrderExcelAssembler.assemble(orders, orderItems, subOrders);
        }
        ExcelUtils.write(response, "交易订单.xls", "订单列表", TradeOrderExcelVO.class, data);
    }

    @PutMapping("/cancel")
    @Operation(summary = "运营取消订单")
    @PreAuthorize("@ss.hasPermission('trade:order:update')")
    public CommonResult<Boolean> cancelOrder(@Valid @RequestBody TradeOrderCancelReqVO reqVO) {
        tradeOrderUpdateService.cancelOrderByAdmin(reqVO.getId(), reqVO.getReason());
        return success(true);
    }

    @PostMapping("/refund")
    @Operation(summary = "订单部分退款")
    @PreAuthorize("@ss.hasPermission('trade:order:refund')")
    public CommonResult<Boolean> refundOrder(@Valid @RequestBody TradeOrderRefundReqVO reqVO) {
        tradeOrderUpdateService.refundOrderPartially(reqVO, getClientIP());
        return success(true);
    }

    @PutMapping("/reopen-after-sale")
    @Operation(summary = "重新开放整单售后七天")
    @PreAuthorize("@ss.hasPermission('trade:order:reopen-after-sale')")
    public CommonResult<Boolean> reopenAfterSale(@RequestParam("id") Long id) {
        tradeOrderUpdateService.reopenAfterSale(id);
        return success(true);
    }

    @GetMapping("/get-detail")
    @Operation(summary = "获得交易订单详情")
    @Parameter(name = "id", description = "订单编号", required = true, example = "1")
    @PreAuthorize("@ss.hasPermission('trade:order:query')")
    public CommonResult<TradeOrderDetailRespVO> getOrderDetail(@RequestParam("id") Long id) {
        // 查询订单
        TradeOrderDO order = tradeOrderQueryService.getAdminOrderIncludingDeleted(id);
        if (order == null) {
            return success(null);
        }
        // 查询订单项
        List<TradeOrderItemDO> orderItems = tradeOrderQueryService.getOrderItemListByOrderId(id);
        List<cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderSubDO> subOrders =
                tradeOrderQueryService.getOrderSubListByOrderIdIncludingDeleted(id);

        // 拼接数据
        MemberUserRespDTO user = memberUserApi.getUser(order.getUserId()).getCheckedData();
        MemberUserRespDTO brokerageUser = order.getBrokerageUserId() != null ?
                memberUserApi.getUser(order.getBrokerageUserId()).getCheckedData() : null;
        List<TradeOrderLogDO> orderLogs = tradeOrderLogService.getOrderLogListByOrderId(id);
        TradeOrderDetailRespVO result = TradeOrderConvert.INSTANCE.convert(order, orderItems, orderLogs, user, brokerageUser);
        result.setSfWaybillAvailable(logisticsWaybillService.getOrderIdsWithSfWaybills(Set.of(id)).contains(id));
        result.setCombinationStatus(tradeOrderQueryService.getCombinationStatuses(List.of(order)).get(id));
        result.setAfterSaleExpireTime(AfterSalePeriod.deadline(order));
        result.setCanReopenAfterSale(AfterSalePeriod.canReopen(order, orderItems, LocalDateTime.now()));
        result.setReshipments(tradeOrderQueryService.getReshipments(id));
        result.setCanReship(subOrders.isEmpty() && TradeOrderReshipmentService.canReship(order, null));
        result.setSubOrders(convertList(subOrders, sub -> BeanUtils.toBean(sub, TradeOrderSubRespVO.class)
                .setCanReship(TradeOrderReshipmentService.canReship(order, sub))));
        var editable = tradeOrderUpdateService.getEditableMerchantRemarkSubOrderIds(List.of(order), subOrders);
        result.getSubOrders().forEach(sub -> sub.setMerchantRemarkEditable(editable.contains(sub.getId())));
        List<TradeWechatShippingTaskDO> shippingTasks = tradeWechatShippingService.getTasks(id);
        result.setWechatShipping(TradeOrderWechatShippingRespVO.summarize(shippingTasks));
        result.getSubOrders().forEach(sub -> sub.setWechatShipping(TradeOrderWechatShippingRespVO.summarize(
                shippingTasks.stream().filter(task -> sub.getId().equals(task.getSubOrderId())).toList())));
        return success(result);
    }

    @GetMapping("/get-express-track-list")
    @Operation(summary = "获得交易订单的物流轨迹")
    @Parameter(name = "id", description = "交易订单编号")
    @PreAuthorize("@ss.hasPermission('trade:order:query')")
    public CommonResult<List<?>> getOrderExpressTrackList(@RequestParam("id") Long id) {
        return success(TradeOrderConvert.INSTANCE.convertList02(
                tradeOrderQueryService.getExpressTrackList(id)));
    }

    @PostMapping("/reshipment/create")
    @Operation(summary = "批量登记补寄包裹")
    @PreAuthorize("@ss.hasPermission('trade:order:update')")
    public CommonResult<Boolean> createReshipments(@Valid @RequestBody TradeOrderReshipmentReqVO.Create request) {
        reshipmentService.create(request);
        return success(true);
    }

    @PutMapping("/reshipment/update")
    @Operation(summary = "修改补寄运单")
    @PreAuthorize("@ss.hasPermission('trade:order:update')")
    public CommonResult<Boolean> updateReshipment(@Valid @RequestBody TradeOrderReshipmentReqVO.Update request) {
        reshipmentService.update(request);
        return success(true);
    }

    @DeleteMapping("/reshipment/delete")
    @Operation(summary = "撤销补寄记录")
    @PreAuthorize("@ss.hasPermission('trade:order:update')")
    public CommonResult<Boolean> deleteReshipment(@RequestParam("orderId") Long orderId, @RequestParam("id") Long id) {
        reshipmentService.delete(orderId, id);
        return success(true);
    }

    @PutMapping("/delivery")
    @Operation(summary = "订单发货")
    @PreAuthorize("@ss.hasPermission('trade:order:update')")
    public CommonResult<Boolean> deliveryOrder(@Valid @RequestBody TradeOrderDeliveryReqVO deliveryReqVO) {
        logisticsWaybillService.deliverManually(deliveryReqVO);
        return success(true);
    }

    @PutMapping("/retry-wechat-shipping")
    @Operation(summary = "重新排队处理微信发货任务")
    @PreAuthorize("@ss.hasPermission('trade:order:update')")
    public CommonResult<Boolean> retryWechatShipping(@RequestParam("id") Long id,
            @RequestParam(value = "subOrderId", required = false) Long subOrderId) {
        tradeWechatShippingService.retry(id, subOrderId);
        return success(true);
    }

    @PutMapping("/update-sub-order-merchant-remark")
    @Operation(summary = "按子单修改装箱明细商家备注")
    @PreAuthorize("@ss.hasPermission('trade:order:update')")
    public CommonResult<Boolean> updateSubOrderMerchantRemark(@Valid @RequestBody TradeOrderSubMerchantRemarkReqVO reqVO) {
        tradeOrderUpdateService.updateSubOrderMerchantRemark(reqVO);
        return success(true);
    }

    @PutMapping("/update-remark")
    @Operation(summary = "订单备注")
    @PreAuthorize("@ss.hasPermission('trade:order:update')")
    public CommonResult<Boolean> updateOrderRemark(@RequestBody TradeOrderRemarkReqVO reqVO) {
        tradeOrderUpdateService.updateOrderRemark(reqVO);
        return success(true);
    }

    @PutMapping("/update-price")
    @Operation(summary = "订单调价")
    @PreAuthorize("@ss.hasPermission('trade:order:update')")
    public CommonResult<Boolean> updateOrderPrice(@Valid @RequestBody TradeOrderUpdatePriceReqVO reqVO) {
        tradeOrderUpdateService.updateOrderPrice(reqVO);
        return success(true);
    }

    @PutMapping("/update-address")
    @Operation(summary = "修改订单收货地址")
    @PreAuthorize("@ss.hasPermission('trade:order:update')")
    public CommonResult<Boolean> updateOrderAddress(@Valid @RequestBody TradeOrderUpdateAddressReqVO reqVO) {
        tradeOrderUpdateService.updateOrderAddress(reqVO);
        return success(true);
    }

    @PutMapping("/pick-up-by-id")
    @Operation(summary = "订单核销")
    @Parameter(name = "id", description = "交易订单编号")
    @PreAuthorize("@ss.hasPermission('trade:order:pick-up')")
    public CommonResult<Boolean> pickUpOrderById(@RequestParam("id") Long id) {
        tradeOrderUpdateService.pickUpOrderByAdmin(getLoginUserId(), id);
        return success(true);
    }

    @PutMapping("/pick-up-by-verify-code")
    @Operation(summary = "订单核销")
    @Parameter(name = "pickUpVerifyCode", description = "自提核销码")
    @PreAuthorize("@ss.hasPermission('trade:order:pick-up')")
    public CommonResult<Boolean> pickUpOrderByVerifyCode(@RequestParam("pickUpVerifyCode") String pickUpVerifyCode) {
        tradeOrderUpdateService.pickUpOrderByAdmin(getLoginUserId(), pickUpVerifyCode);
        return success(true);
    }

    @GetMapping("/get-by-pick-up-verify-code")
    @Operation(summary = "查询核销码对应的订单")
    @Parameter(name = "pickUpVerifyCode", description = "自提核销码")
    @PreAuthorize("@ss.hasPermission('trade:order:query')")
    public CommonResult<TradeOrderDetailRespVO> getByPickUpVerifyCode(@RequestParam("pickUpVerifyCode") String pickUpVerifyCode) {
        TradeOrderDO tradeOrder = tradeOrderUpdateService.getByPickUpVerifyCode(pickUpVerifyCode);
        return success(TradeOrderConvert.INSTANCE.convert2(tradeOrder, null));
    }

}
