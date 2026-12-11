package cn.iocoder.yudao.module.trade.service.price.calculator;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.lang.Assert;
import cn.hutool.core.util.StrUtil;
import cn.iocoder.yudao.framework.common.enums.CommonStatusEnum;
import cn.iocoder.yudao.framework.common.util.collection.CollectionUtils;
import cn.iocoder.yudao.module.member.api.address.MemberAddressApi;
import cn.iocoder.yudao.module.member.api.address.dto.MemberAddressRespDTO;
import cn.iocoder.yudao.module.trade.dal.dataobject.config.TradeConfigDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.delivery.DeliveryExpressTemplateDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.logistics.MerchantShippingCardDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.delivery.DeliveryPickUpStoreDO;
import cn.iocoder.yudao.module.trade.enums.delivery.DeliveryExpressChargeModeEnum;
import cn.iocoder.yudao.module.trade.enums.delivery.DeliveryTypeEnum;
import cn.iocoder.yudao.module.trade.service.config.TradeConfigService;
import cn.iocoder.yudao.module.trade.service.delivery.DeliveryExpressTemplateService;
import cn.iocoder.yudao.module.trade.service.delivery.DeliveryPickUpStoreService;
import cn.iocoder.yudao.module.trade.service.delivery.bo.DeliveryExpressTemplateRespBO;
import cn.iocoder.yudao.module.trade.service.logistics.MerchantShippingCardService;
import cn.iocoder.yudao.module.trade.service.price.bo.TradePriceCalculateReqBO;
import cn.iocoder.yudao.module.trade.service.price.bo.TradePriceCalculateRespBO;
import cn.iocoder.yudao.module.trade.service.price.bo.TradePriceCalculateRespBO.OrderItem;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.framework.common.util.collection.CollectionUtils.*;
import static cn.iocoder.yudao.module.trade.enums.ErrorCodeConstants.*;

/**
 * 运费的 {@link TradePriceCalculator} 实现类
 *
 * @author jason
 */
@Component
@Order(TradePriceCalculator.ORDER_DELIVERY)
@Slf4j
public class TradeDeliveryPriceCalculator implements TradePriceCalculator {

    @Resource
    private MemberAddressApi addressApi;

    @Resource
    private DeliveryPickUpStoreService deliveryPickUpStoreService;
    @Resource
    private DeliveryExpressTemplateService deliveryExpressTemplateService;
    @Resource
    private TradeConfigService tradeConfigService;
    @Resource
    private MerchantShippingCardService shippingCardService;

    @Override
    public void calculate(TradePriceCalculateReqBO param, TradePriceCalculateRespBO result) {
        if (param.getDeliveryType() == null) {
            return;
        }
        // 校验是不是存在商品不能门店自提，或者不能快递发货的情况。就是说，配送方式不匹配哈
        if (CollectionUtils.anyMatch(result.getItems(), item -> !item.getDeliveryTypes().contains(param.getDeliveryType()))) {
            throw exception(PRICE_CALCULATE_DELIVERY_PRICE_TYPE_ILLEGAL);
        }

        if (DeliveryTypeEnum.PICK_UP.getType().equals(param.getDeliveryType())) {
            calculateByPickUp(param);
        } else if (DeliveryTypeEnum.EXPRESS.getType().equals(param.getDeliveryType())) {
            calculateExpress(param, result);
        }
    }

    private void calculateByPickUp(TradePriceCalculateReqBO param) {
        if (param.getPickUpStoreId() == null) {
            // 价格计算时，如果为空就不算~最终下单，会校验该字段不允许空
            return;
        }
        DeliveryPickUpStoreDO pickUpStore = deliveryPickUpStoreService.getDeliveryPickUpStore(param.getPickUpStoreId());
        if (pickUpStore == null || CommonStatusEnum.DISABLE.getStatus().equals(pickUpStore.getStatus())) {
            throw exception(PICK_UP_STORE_NOT_EXISTS);
        }
    }

    // ========= 快递发货 ==========

    private void calculateExpress(TradePriceCalculateReqBO param, TradePriceCalculateRespBO result) {
        List<OrderItem> selectedItem = filterList(result.getItems(), OrderItem::getSelected);
        if (selectedItem.isEmpty()) {
            return;
        }
        Set<Long> deliveryTemplateIds = convertSet(selectedItem, OrderItem::getDeliveryTemplateId);
        // 未选择收货地址、活动包邮也需要知道实际发货地。
        Map<Long, DeliveryExpressTemplateDO> templates = convertMap(
                deliveryExpressTemplateService.getDeliveryExpressTemplateList(deliveryTemplateIds), DeliveryExpressTemplateDO::getId);
        Map<Origin, MerchantShippingCardDO> cards = new LinkedHashMap<>();
        for (OrderItem item : selectedItem) {
            DeliveryExpressTemplateDO template = templates.get(item.getDeliveryTemplateId());
            if (template == null) {
                throw exception(TRADE_MERCHANT_SF_CONFIG_INVALID, "商品缺少有效运费模板，请在商品中选择运费模板");
            }
            boolean legacySharedTemplate = template.getMerchantId() == null && template.getBillingCardId() == null;
            if (item.getMerchantId() == null || (!legacySharedTemplate && !item.getMerchantId().equals(template.getMerchantId()))) {
                throw exception(TRADE_MERCHANT_SF_CONFIG_INVALID, "商品运费模板与商家不匹配");
            }
            Origin origin = new Origin(item.getMerchantId(), template.getBillingCardId());
            item.setShippingCard(cards.computeIfAbsent(origin,
                    key -> shippingCardService.requireForUse(key.merchantId(), key.cardId())));
        }
        // 0. 得到收件地址区域
        if (param.getAddressId() == null) {
            // 价格计算时，如果为空就不算~最终下单，会校验该字段不允许空
            return;
        }
        MemberAddressRespDTO address = addressApi.getAddress(param.getAddressId(), param.getUserId()).getCheckedData();
        Assert.notNull(address, "收件人({})的地址，不能为空", param.getUserId());

        Map<Long, DeliveryExpressTemplateRespBO> expressTemplateMap =
                deliveryExpressTemplateService.getExpressTemplateMapByIdsAndArea(deliveryTemplateIds, address.getAreaId());
        // 2.2 计算配送费用
        if (CollUtil.isEmpty(expressTemplateMap)
                || !expressTemplateMap.keySet().containsAll(deliveryTemplateIds)) {
            log.error("[calculate][找不到商品 templateIds {} areaId{} 对应的运费模板]", deliveryTemplateIds, address.getAreaId());
            throw exception(PRICE_CALCULATE_DELIVERY_PRICE_TEMPLATE_NOT_FOUND);
        }
        // 先确认每个发货地都能送到收货地址，再应用活动或包裹包邮。
        if (Boolean.TRUE.equals(result.getFreeDelivery())) {
            return;
        }
        List<OrderItem> chargeableItems = getChargeableItems(selectedItem);
        if (chargeableItems.isEmpty()) {
            return;
        }
        calculateDeliveryPrice(chargeableItems, expressTemplateMap, result);
    }

    private record Origin(Long merchantId, Long cardId) {
        static Origin of(OrderItem item) {
            return new Origin(item.getMerchantId(), item.getShippingOriginId());
        }
    }

    /** 全局包邮门槛按各发货包裹独立判断。 */
    private List<OrderItem> getChargeableItems(List<OrderItem> items) {
        TradeConfigDO config = tradeConfigService.getTradeConfig();
        if (config == null || !Boolean.TRUE.equals(config.getDeliveryExpressFreeEnabled())) {
            return items;
        }
        Map<Origin, Integer> totals = new LinkedHashMap<>();
        for (OrderItem item : items) {
            totals.merge(Origin.of(item), item.getPayPrice(), Integer::sum);
        }
        return items.stream().filter(item -> totals.get(Origin.of(item)) < config.getDeliveryExpressFreePrice()).toList();
    }

    private void calculateDeliveryPrice(List<OrderItem> selectedSkus,
                                        Map<Long, DeliveryExpressTemplateRespBO> expressTemplateMap,
                                        TradePriceCalculateRespBO result) {
        // 旧模板可由多个商家共用，各商家独立计首费、续费和包邮门槛。
        record MerchantTemplate(Long merchantId, Long templateId) {}
        Map<MerchantTemplate, List<OrderItem>> itemsByTemplate = convertMultiMap(selectedSkus,
                item -> new MerchantTemplate(item.getMerchantId(), item.getDeliveryTemplateId()));
        for (var entry : itemsByTemplate.entrySet()) {
            List<OrderItem> orderItems = entry.getValue();
            DeliveryExpressTemplateRespBO templateBO = expressTemplateMap.get(entry.getKey().templateId());
            // 1. 优先判断是否包邮。如果包邮不计算快递运费
            if (isExpressTemplateFree(orderItems, templateBO.getChargeMode(), templateBO.getFree())) {
                continue;
            }
            // 2. 计算快递运费
            calculateExpressFeeByChargeMode(orderItems, templateBO.getChargeMode(), templateBO.getCharge());
        }
        TradePriceCalculatorHelper.recountAllPrice(result);
    }

    /**
     * 按配送方式来计算运费
     *
     * @param orderItems     SKU 商品项目
     * @param chargeMode     配送计费方式
     * @param templateCharge 快递运费配置
     */
    private void calculateExpressFeeByChargeMode(List<OrderItem> orderItems, Integer chargeMode,
                                                 DeliveryExpressTemplateRespBO.Charge templateCharge) {
        if (templateCharge == null) {
            throw exception(PRICE_CALCULATE_DELIVERY_PRICE_TEMPLATE_NOT_FOUND);
        }
        BigDecimal totalChargeValue = getTotalChargeValue(orderItems, chargeMode);
        // 1. 计算 SKU 商品快递费用
        int deliveryPrice;
        BigDecimal startCount = BigDecimal.valueOf(templateCharge.getStartCount());
        if (totalChargeValue.compareTo(startCount) <= 0) {
            deliveryPrice = templateCharge.getStartPrice();
        } else {
            int extraNum = totalChargeValue.subtract(startCount)
                    .divide(BigDecimal.valueOf(templateCharge.getExtraCount()), 0, RoundingMode.CEILING).intValueExact();
            int extraPrice = templateCharge.getExtraPrice() * extraNum;
            deliveryPrice = templateCharge.getStartPrice() + extraPrice;
        }

        // 2. 分摊快递费用到 SKU. 退费的时候，可能按照 SKU 考虑退费金额
        int remainPrice = deliveryPrice;
        for (int i = 0; i < orderItems.size(); i++) {
            TradePriceCalculateRespBO.OrderItem item = orderItems.get(i);
            int partPrice;
            if (i < orderItems.size() - 1) { // 减一的原因，是因为拆分时，如果按照比例，可能会出现.所以最后一个，使用反减
                partPrice = totalChargeValue.signum() == 0 ? 0 : getChargeValue(item, chargeMode)
                        .multiply(BigDecimal.valueOf(deliveryPrice)).divide(totalChargeValue, 0, RoundingMode.DOWN).intValueExact();
                remainPrice -= partPrice;
            } else {
                partPrice = remainPrice;
            }
            Assert.isTrue(partPrice >= 0, "分摊金额必须大于等于 0");
            // 更新快递运费
            item.setDeliveryPrice(partPrice);
            TradePriceCalculatorHelper.recountPayPrice(item);
        }
    }

    /**
     * 检查是否包邮
     *
     * @param chargeMode   配送计费方式
     * @param templateFree 包邮配置
     */
    private boolean isExpressTemplateFree(List<OrderItem> orderItems, Integer chargeMode,
                                          DeliveryExpressTemplateRespBO.Free templateFree) {
        if (templateFree == null) {
            return false;
        }
        BigDecimal totalChargeValue = getTotalChargeValue(orderItems, chargeMode);
        int totalPrice = TradePriceCalculatorHelper.calculateTotalPayPrice(orderItems);
        return totalChargeValue.compareTo(BigDecimal.valueOf(templateFree.getFreeCount())) >= 0 && totalPrice >= templateFree.getFreePrice();
    }

    private BigDecimal getTotalChargeValue(List<OrderItem> orderItems, Integer chargeMode) {
        BigDecimal total = BigDecimal.ZERO;
        for (OrderItem item : orderItems) {
            total = total.add(getChargeValue(item, chargeMode));
        }
        return total;
    }

    private BigDecimal getChargeValue(OrderItem orderItem, Integer chargeMode) {
        BigDecimal count = BigDecimal.valueOf(orderItem.getCount());
        Double unit = switch (DeliveryExpressChargeModeEnum.valueOf(chargeMode)) {
            case COUNT -> 1D;
            case WEIGHT -> orderItem.getWeight();
            case VOLUME -> orderItem.getVolume();
            default -> throw new IllegalArgumentException(StrUtil.format("未知的计费模式({})", chargeMode));
        };
        return unit == null ? BigDecimal.ZERO : BigDecimal.valueOf(unit).multiply(count);
    }

}
