package cn.iocoder.yudao.module.trade.controller.app.order;

import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.module.pay.api.notify.dto.PayOrderNotifyReqDTO;
import cn.iocoder.yudao.module.promotion.enums.combination.CombinationRecordStatusEnum;
import cn.iocoder.yudao.framework.common.util.object.BeanUtils;
import cn.iocoder.yudao.module.trade.controller.app.order.vo.*;
import cn.iocoder.yudao.module.trade.controller.app.order.vo.item.AppTradeOrderItemCommentCreateReqVO;
import cn.iocoder.yudao.module.trade.controller.app.order.vo.item.AppTradeOrderItemRespVO;
import cn.iocoder.yudao.module.trade.convert.order.TradeOrderConvert;
import cn.iocoder.yudao.module.trade.dal.dataobject.delivery.DeliveryExpressDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderItemDO;
import cn.iocoder.yudao.module.trade.enums.order.TradeOrderItemAfterSaleStatusEnum;
import cn.iocoder.yudao.module.trade.enums.order.TradeOrderStatusEnum;
import cn.iocoder.yudao.module.trade.framework.order.config.TradeOrderProperties;
import cn.iocoder.yudao.module.trade.service.order.TradeWechatShippingService;
import cn.iocoder.yudao.module.trade.service.aftersale.AfterSalePeriod;
import cn.iocoder.yudao.module.trade.service.aftersale.AfterSaleService;
import cn.iocoder.yudao.module.trade.service.delivery.DeliveryExpressService;
import cn.iocoder.yudao.module.trade.service.delivery.DeliveryExpressTemplateService;
import cn.iocoder.yudao.module.trade.service.order.TradeOrderQueryService;
import cn.iocoder.yudao.module.trade.service.order.TradeOrderUpdateService;
import cn.iocoder.yudao.module.trade.service.order.WechatWaybillQueryService;
import cn.iocoder.yudao.module.trade.service.price.TradePriceService;
import com.google.common.collect.Maps;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.Parameters;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.annotation.security.PermitAll;
import jakarta.validation.Valid;
import lombok.extern.slf4j.Slf4j;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderSubDO;

import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;
import static cn.iocoder.yudao.framework.common.util.collection.CollectionUtils.convertSet;
import static cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils.getLoginUserId;

@Tag(name = "用户 App - 交易订单")
@RestController
@RequestMapping("/trade/order")
@Validated
@Slf4j
public class AppTradeOrderController {

    @Resource
    private TradeOrderUpdateService tradeOrderUpdateService;
    @Resource
    private TradeOrderQueryService tradeOrderQueryService;
    @Resource
    private DeliveryExpressService deliveryExpressService;
    @Resource
    private DeliveryExpressTemplateService deliveryTemplateService;
    @Resource
    private AfterSaleService afterSaleService;
    @Resource
    private TradePriceService priceService;
    @Resource
    private WechatWaybillQueryService wechatWaybillQueryService;
    @Resource
    private TradeWechatShippingService tradeWechatShippingService;

    @Resource
    private TradeOrderProperties tradeOrderProperties;

    @GetMapping("/settlement")
    @Operation(summary = "获得订单结算信息")
    public CommonResult<AppTradeOrderSettlementRespVO> settlementOrder(@Valid AppTradeOrderSettlementReqVO settlementReqVO) {
        return success(tradeOrderUpdateService.settlementOrder(getLoginUserId(), settlementReqVO));
    }

    @GetMapping("/delivery-available")
    @Operation(summary = "检查商品是否支持快递配送至指定地区")
    public CommonResult<Boolean> deliveryAvailable(@RequestParam("spuId") Long spuId,
                                                   @RequestParam("areaId") Integer areaId) {
        return success(deliveryTemplateService.supportsProductArea(spuId, areaId));
    }

    @GetMapping("/settlement-product")
    @Operation(summary = "获得商品结算信息", description = "用于商品列表、商品详情，获得参与活动后的价格信息")
    @Parameter(name = "spuIds", description = "商品 SPU 编号数组")
    @PermitAll
    public CommonResult<List<AppTradeProductSettlementRespVO>> settlementProduct(@RequestParam("spuIds") List<Long> spuIds) {
        return success(priceService.calculateProductPrice(getLoginUserId(), spuIds));
    }

    @PostMapping("/create")
    @Operation(summary = "创建订单")
    public CommonResult<AppTradeOrderCreateRespVO> createOrder(@Valid @RequestBody AppTradeOrderCreateReqVO createReqVO) {
        TradeOrderDO order = tradeOrderUpdateService.createOrder(getLoginUserId(), createReqVO);
        return success(new AppTradeOrderCreateRespVO().setId(order.getId()).setPayOrderId(order.getPayOrderId()));
    }

    @PutMapping("/update-buyer-remark")
    @Operation(summary = "按商家修改买家备注")
    public CommonResult<Boolean> updateBuyerRemark(@Valid @RequestBody AppTradeOrderBuyerRemarkUpdateReqVO reqVO) {
        tradeOrderUpdateService.updateBuyerRemark(getLoginUserId(), reqVO);
        return success(true);
    }

    @PostMapping("/update-paid")
    @Operation(summary = "更新订单为已支付") // 由 pay-module 支付服务，进行回调，可见 PayNotifyJob
    @PermitAll
    public CommonResult<Boolean> updateOrderPaid(@RequestBody PayOrderNotifyReqDTO notifyReqDTO) {
        tradeOrderUpdateService.updateOrderPaid(Long.valueOf(notifyReqDTO.getMerchantOrderId()),
                notifyReqDTO.getPayOrderId());
        return success(true);
    }

    @GetMapping("/get-detail")
    @Operation(summary = "获得交易订单")
    @Parameters({
            @Parameter(name = "id", description = "交易订单编号"),
            @Parameter(name = "sync", description = "是否同步支付状态", example = "true")
    })
    public CommonResult<AppTradeOrderDetailRespVO> getOrderDetail(@RequestParam("id") Long id,
                                                                  @RequestParam(value = "sync", required = false) Boolean sync) {
        // 1.1 查询订单
        TradeOrderDO order = tradeOrderQueryService.getOrder(getLoginUserId(), id);
        if (order == null) {
            return success(null);
        }
        // 1.2 sync 仅在等待支付
        if (Boolean.TRUE.equals(sync)
                && TradeOrderStatusEnum.isUnpaid(order.getStatus()) && !order.getPayStatus()) {
            tradeOrderUpdateService.syncOrderPayStatusQuietly(order.getId(), order.getPayOrderId());
            // 重新查询，因为同步后，可能会有变化
            order = tradeOrderQueryService.getOrder(id);
        }

        // 2.1 查询订单项
        List<TradeOrderItemDO> orderItems = tradeOrderQueryService.getOrderItemListByOrderId(order.getId());
        List<cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderSubDO> subOrders = tradeOrderQueryService.getOrderSubListByOrderId(order.getId());
        // 2.2 查询物流公司
        DeliveryExpressDO express = order.getLogisticsId() != null && order.getLogisticsId() > 0 ?
                deliveryExpressService.getDeliveryExpress(order.getLogisticsId()) : null;
        // 2.3 最终组合
        AppTradeOrderDetailRespVO result = TradeOrderConvert.INSTANCE.convert02(order, orderItems, tradeOrderProperties, express);
        result.setCombinationStatus(tradeOrderQueryService.getCombinationStatuses(List.of(order)).get(id));
        fillAfterSaleEligibility(result.getStatus(), result.getCombinationStatus(), result.getAfterSaleExpireTime(), result.getItems());
        result.setSubOrders(numberParcels(subOrders));
        result.setReshipments(tradeOrderQueryService.getReshipments(order.getId()));
        var editable = tradeOrderUpdateService.getEditableBuyerRemarkMerchantIds(order, subOrders);
        result.getSubOrders().forEach(sub -> sub.setBuyerRemarkEditable(editable.contains(sub.getMerchantId())));
        fillParcelCarriers(result.getSubOrders(), express);
        result.setWechatReceipt(tradeWechatShippingService.getReceipts(List.of(order)).get(order.getId()));
        return success(result);
    }

    private List<AppTradeOrderSubRespVO> numberParcels(List<TradeOrderSubDO> subOrders) {
        var parcels = BeanUtils.toBean(subOrders.stream()
                .sorted(Comparator.comparing(TradeOrderSubDO::getId)).toList(), AppTradeOrderSubRespVO.class);
        for (int index = 0; index < parcels.size(); index++) {
            parcels.get(index).setParcelIndex(index + 1);
        }
        return parcels;
    }

    void fillParcelCarriers(List<AppTradeOrderSubRespVO> parcels, DeliveryExpressDO mainCarrier) {
        Map<Long, DeliveryExpressDO> carriers = Maps.newHashMap();
        if (mainCarrier != null) {
            carriers.put(mainCarrier.getId(), mainCarrier);
        }
        for (AppTradeOrderSubRespVO parcel : parcels) {
            Long id = parcel.getLogisticsId();
            if (id != null && id > 0) {
                DeliveryExpressDO carrier = carriers.computeIfAbsent(id, deliveryExpressService::getDeliveryExpress);
                if (carrier != null) {
                    parcel.setLogisticsName(carrier.getName());
                }
            }
        }
    }

    @GetMapping("/get-express-track-list")
    @Operation(summary = "获得交易订单的物流轨迹")
    @Parameter(name = "id", description = "交易订单编号")
    public CommonResult<List<AppOrderExpressTrackRespDTO>> getOrderExpressTrackList(@RequestParam("id") Long id,
            @RequestParam(value = "subOrderId", required = false) Long subOrderId,
            @RequestParam(value = "reshipmentId", required = false) Long reshipmentId) {
        if (reshipmentId != null) {
            return success(TradeOrderConvert.INSTANCE.convertList02(
                    tradeOrderQueryService.getReshipmentTrackList(id, getLoginUserId(), subOrderId, reshipmentId)));
        }
        return success(TradeOrderConvert.INSTANCE.convertList02(
                subOrderId == null ? tradeOrderQueryService.getExpressTrackList(id, getLoginUserId())
                        : tradeOrderQueryService.getPackageTrackList(id, getLoginUserId(), subOrderId)));
    }

    @PostMapping("/ensure-wechat-waybill-token")
    @Operation(summary = "生成微信物流查询组件运单令牌")
    @Parameter(name = "id", description = "交易订单编号", required = true)
    public CommonResult<String> ensureWechatWaybillToken(@RequestParam("id") Long id) {
        return success(wechatWaybillQueryService.ensureWechatWaybillToken(getLoginUserId(), id));
    }

    @GetMapping("/page")
    @Operation(summary = "获得交易订单分页")
    public CommonResult<PageResult<AppTradeOrderPageItemRespVO>> getOrderPage(AppTradeOrderPageReqVO reqVO) {
        // 查询订单
        PageResult<TradeOrderDO> pageResult = tradeOrderQueryService.getOrderPage(getLoginUserId(), reqVO);
        // 查询订单项
        List<TradeOrderItemDO> orderItems = tradeOrderQueryService.getOrderItemListByOrderId(
                convertSet(pageResult.getList(), TradeOrderDO::getId));
        if (TradeOrderStatusEnum.isUndelivered(reqVO.getStatus())) {
            orderItems = orderItems.stream().filter(TradeOrderItemDO::isPendingShipmentItem).toList();
        }
        // 最终组合
        PageResult<AppTradeOrderPageItemRespVO> result = TradeOrderConvert.INSTANCE.convertPage02(
                pageResult, orderItems, tradeOrderProperties);
        var parcels = tradeOrderQueryService.getOrderSubListByOrderIds(convertSet(pageResult.getList(), TradeOrderDO::getId))
                .stream().collect(Collectors.groupingBy(TradeOrderSubDO::getOrderId));
        for (var row : result.getList()) {
            var visible = numberParcels(parcels.getOrDefault(row.getId(), List.of()));
            row.setParcelCount(visible.size());
            if (TradeOrderStatusEnum.isUndelivered(reqVO.getStatus())) {
                var visibleIds = convertSet(row.getItems(), AppTradeOrderItemRespVO::getSubOrderId);
                visible = visible.stream().filter(parcel -> visibleIds.contains(parcel.getId())).toList();
            }
            row.setSubOrders(visible);
        }
        Map<Long, Integer> combinationStatuses = tradeOrderQueryService.getCombinationStatuses(pageResult.getList());
        result.getList().forEach(row -> {
            row.setCombinationStatus(combinationStatuses.get(row.getId()));
            fillAfterSaleEligibility(row.getStatus(), row.getCombinationStatus(), row.getAfterSaleExpireTime(), row.getItems());
        });
        Map<Long, TradeWechatShippingService.Receipt> receipts = tradeWechatShippingService.getReceipts(pageResult.getList());
        result.getList().forEach(order -> order.setWechatReceipt(receipts.get(order.getId())));
        return success(result);
    }

    private void fillAfterSaleEligibility(Integer status, Integer combinationStatus, LocalDateTime deadline,
                                          List<AppTradeOrderItemRespVO> items) {
        if (items == null) {
            return;
        }
        boolean allowed = TradeOrderStatusEnum.havePaid(status)
                && !CombinationRecordStatusEnum.isInProgress(combinationStatus)
                && !AfterSalePeriod.isExpired(status, deadline, LocalDateTime.now());
        items.forEach(item -> item.setCanApplyAfterSale(allowed
                && TradeOrderItemAfterSaleStatusEnum.isNone(item.getAfterSaleStatus())));
    }

    @GetMapping("/get-count")
    @Operation(summary = "获得交易订单数量")
    public CommonResult<Map<String, Long>> getOrderCount() {
        Map<String, Long> orderCount = Maps.newLinkedHashMapWithExpectedSize(5);
        // 全部
        orderCount.put("allCount", tradeOrderQueryService.getOrderCount(getLoginUserId(), null, null));
        // 待付款（未支付）
        orderCount.put("unpaidCount", tradeOrderQueryService.getOrderCount(getLoginUserId(),
                TradeOrderStatusEnum.UNPAID.getStatus(), null));
        // 待发货
        orderCount.put("undeliveredCount", tradeOrderQueryService.getOrderCount(getLoginUserId(),
                TradeOrderStatusEnum.UNDELIVERED.getStatus(), null));
        // 待收货
        orderCount.put("deliveredCount", tradeOrderQueryService.getOrderCount(getLoginUserId(),
                TradeOrderStatusEnum.DELIVERED.getStatus(), null));
        // 待评价
        orderCount.put("uncommentedCount", tradeOrderQueryService.getOrderCount(getLoginUserId(),
                TradeOrderStatusEnum.COMPLETED.getStatus(), false));
        // 售后数量
        orderCount.put("afterSaleCount", afterSaleService.getApplyingAfterSaleCount(getLoginUserId()));
        return success(orderCount);
    }

    @PutMapping("/receive")
    @Operation(summary = "确认交易订单收货")
    @Parameter(name = "id", description = "交易订单编号")
    public CommonResult<Boolean> receiveOrder(@RequestParam("id") Long id) {
        tradeOrderUpdateService.receiveOrderByMember(getLoginUserId(), id);
        return success(true);
    }

    @DeleteMapping("/cancel")
    @Operation(summary = "取消交易订单")
    @Parameter(name = "id", description = "交易订单编号")
    public CommonResult<Boolean> cancelOrder(@RequestParam("id") Long id) {
        tradeOrderUpdateService.cancelOrderByMember(getLoginUserId(), id);
        return success(true);
    }

    @DeleteMapping("/delete")
    @Operation(summary = "删除交易订单")
    @Parameter(name = "id", description = "交易订单编号")
    public CommonResult<Boolean> deleteOrder(@RequestParam("id") Long id) {
        tradeOrderUpdateService.deleteOrder(getLoginUserId(), id);
        return success(true);
    }

    // ========== 订单项 ==========

    @GetMapping("/item/get")
    @Operation(summary = "获得交易订单项")
    @Parameter(name = "id", description = "交易订单项编号")
    public CommonResult<AppTradeOrderItemRespVO> getOrderItem(@RequestParam("id") Long id) {
        TradeOrderItemDO item = tradeOrderQueryService.getOrderItem(getLoginUserId(), id);
        return success(TradeOrderConvert.INSTANCE.convert03(item));
    }

    @PostMapping("/item/create-comment")
    @Operation(summary = "创建交易订单项的评价")
    public CommonResult<Long> createOrderItemComment(@RequestBody AppTradeOrderItemCommentCreateReqVO createReqVO) {
        return success(tradeOrderUpdateService.createOrderItemCommentByMember(getLoginUserId(), createReqVO));
    }

}
