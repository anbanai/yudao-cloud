package cn.iocoder.yudao.module.trade.service.price.calculator;

import cn.hutool.core.util.StrUtil;
import cn.iocoder.yudao.framework.common.util.date.LocalDateTimeUtils;
import cn.iocoder.yudao.framework.common.util.object.BeanUtils;
import cn.iocoder.yudao.module.promotion.api.coupon.CouponApi;
import cn.iocoder.yudao.module.promotion.api.coupon.dto.CouponRespDTO;
import cn.iocoder.yudao.module.promotion.enums.common.PromotionDiscountTypeEnum;
import cn.iocoder.yudao.module.promotion.enums.common.PromotionProductScopeEnum;
import cn.iocoder.yudao.module.promotion.enums.common.PromotionTypeEnum;
import cn.iocoder.yudao.module.promotion.enums.coupon.CouponGeneralProductScopeEnum;
import cn.iocoder.yudao.module.promotion.enums.coupon.CouponStatusEnum;
import cn.iocoder.yudao.module.promotion.enums.coupon.CouponTypeEnum;
import cn.iocoder.yudao.module.trade.enums.order.TradeOrderTypeEnum;
import cn.iocoder.yudao.module.trade.service.price.bo.TradePriceCalculateReqBO;
import cn.iocoder.yudao.module.trade.service.price.bo.TradePriceCalculateRespBO;
import cn.iocoder.yudao.module.trade.service.price.bo.TradePriceCalculateRespBO.OrderItem;
import jakarta.annotation.Resource;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.framework.common.util.collection.CollectionUtils.convertList;
import static cn.iocoder.yudao.framework.common.util.collection.CollectionUtils.convertMap;
import static cn.iocoder.yudao.module.trade.enums.ErrorCodeConstants.PRICE_CALCULATE_COUPON_CAN_NOT_USE;
import static cn.iocoder.yudao.module.trade.enums.ErrorCodeConstants.PRICE_CALCULATE_COUPON_NOT_MATCH_NORMAL_ORDER;

@Component
@Order(TradePriceCalculator.ORDER_COUPON)
public class TradeCouponPriceCalculator implements TradePriceCalculator {

    @Resource
    private CouponApi couponApi;

    @Override
    public void calculate(TradePriceCalculateReqBO param, TradePriceCalculateRespBO result) {
        LinkedHashSet<Long> selected = new LinkedHashSet<>();
        if (param.getCouponId() != null) {
            selected.add(param.getCouponId());
        }
        if (param.getCouponIds() != null) {
            selected.addAll(param.getCouponIds());
        }
        if (selected.size() > CouponTypeEnum.MAX_STACK_COUNT || selected.contains(null)) {
            throw exception(PRICE_CALCULATE_COUPON_CAN_NOT_USE, "最多选择3张有效优惠券");
        }
        result.setCouponId(null).setEffectiveCouponIds(new ArrayList<>()).setCouponExclusionReasons(new LinkedHashMap<>())
                .setExchangeOrder(false).setAllowPointStack(true);
        if (!TradeOrderTypeEnum.NORMAL.getType().equals(result.getType())) {
            if (!selected.isEmpty()) {
                throw exception(PRICE_CALCULATE_COUPON_NOT_MATCH_NORMAL_ORDER);
            }
            return;
        }

        List<CouponRespDTO> coupons = couponApi.getCouponListByUserId(param.getUserId(),
                CouponStatusEnum.UNUSED.getStatus()).getCheckedData();
        List<CouponLine> lines = result.getItems().stream().filter(item -> Boolean.TRUE.equals(item.getSelected()))
                .map(CouponLine::new).toList();
        result.setCoupons(convertList(coupons, coupon -> {
            String reason = match(coupon, lines).reason();
            return BeanUtils.toBean(coupon, TradePriceCalculateRespBO.Coupon.class)
                    .setCanStack(TradeCouponStackPolicy.canStack(coupon)).setMatch(reason == null).setMismatchReason(reason);
        }));

        Map<Long, CouponRespDTO> byId = convertMap(coupons, CouponRespDTO::getId);
        List<CouponRespDTO> requested = new ArrayList<>();
        for (Long id : selected) {
            CouponRespDTO coupon = byId.get(id);
            if (coupon == null) {
                reject(param, result, id, "优惠券不存在");
            } else {
                requested.add(coupon);
            }
        }
        // 兑换券按到期时间依次兑换，再将满减券分摊到剩余商品。
        requested.sort(Comparator.comparing((CouponRespDTO c) -> !CouponTypeEnum.isExchange(c.getCouponType()))
                .thenComparing(c -> CouponTypeEnum.isExchange(c.getCouponType()) ? c.getValidEndTime() : null,
                        Comparator.nullsLast(Comparator.naturalOrder())));

        List<CouponRespDTO> applied = new ArrayList<>();
        for (CouponRespDTO coupon : requested) {
            CouponMatch match = match(coupon, lines);
            String reason = match.reason() != null ? match.reason() : TradeCouponStackPolicy.exclusion(coupon, applied);
            if (reason != null) {
                reject(param, result, coupon.getId(), reason);
                continue;
            }
            List<OrderItem> items = convertList(match.lines(), line -> line.item);
            List<Integer> shares = TradePriceCalculatorHelper.divideByProductPayPrice(items, match.amount());
            TradePriceCalculatorHelper.addPromotion(result, items, coupon.getId(), coupon.getName(), PromotionTypeEnum.COUPON.getType(),
                    StrUtil.format("优惠券：省 {} 元", TradePriceCalculatorHelper.formatPrice(match.amount())), shares);
            if (CouponTypeEnum.isExchange(coupon.getCouponType())) {
                CouponLine line = match.lines().get(0);
                line.unitsLeft--;
                result.setExchangeOrder(true);
            }
            for (int i = 0; i < items.size(); i++) {
                OrderItem item = items.get(i);
                item.setCouponPrice(Objects.requireNonNullElse(item.getCouponPrice(), 0) + shares.get(i));
                TradePriceCalculatorHelper.recountPayPrice(item);
            }
            TradePriceCalculatorHelper.recountAllPrice(result);
            applied.add(coupon);
            result.getEffectiveCouponIds().add(coupon.getId());
        }
        if (!applied.isEmpty()) {
            result.setCouponId(applied.get(0).getId());
        }
    }

    private void reject(TradePriceCalculateReqBO param, TradePriceCalculateRespBO result, Long id, String reason) {
        result.getCouponExclusionReasons().put(id, reason);
        if (Boolean.TRUE.equals(param.getStrictCouponSelection())) {
            throw exception(PRICE_CALCULATE_COUPON_CAN_NOT_USE, reason);
        }
    }

    private CouponMatch match(CouponRespDTO coupon, List<CouponLine> lines) {
        if (!LocalDateTimeUtils.isBetween(coupon.getValidStartTime(), coupon.getValidEndTime())) {
            return CouponMatch.excluded("优惠券不在有效期内");
        }
        boolean exchange = CouponTypeEnum.isExchange(coupon.getCouponType());
        List<CouponLine> scope = lines.stream().filter(line -> matchesScope(coupon, line.item)).toList();
        if (scope.isEmpty()) {
            return CouponMatch.excluded(exchange ? "没有匹配兑换券的商品规格" : "优惠券没有匹配的商品");
        }
        if (!exchange && !Boolean.TRUE.equals(coupon.getStackWithPromotion())) {
            scope = scope.stream().filter(line -> line.originalPrice).toList();
            if (scope.isEmpty()) {
                return CouponMatch.excluded("此券仅原价购买时可用");
            }
        }
        // 兑换券的消费门槛由兑换商品以外的购买金额满足。
        int thresholdPrice = exchange ? lines.stream().filter(line -> !matchesScope(coupon, line.item))
                .mapToInt(line -> line.thresholdPrice).sum() : scope.stream().mapToInt(line -> line.thresholdPrice).sum();
        int required = Objects.requireNonNullElse(coupon.getUsePrice(), 0);
        if (thresholdPrice < required) {
            return CouponMatch.excluded(String.format("差 %1$,.2f 元可用优惠券", (required - thresholdPrice) / 100D));
        }
        if (exchange) {
            return scope.stream().filter(line -> line.unitsLeft > 0 && line.item.getPayPrice() > 0)
                    .max(Comparator.comparingInt(CouponLine::exchangePrice))
                    .map(line -> new CouponMatch(List.of(line), line.exchangePrice(), null))
                    .orElseGet(() -> CouponMatch.excluded("可兑换的商品件数不足"));
        }
        scope = scope.stream().filter(line -> line.item.getPayPrice() > 0).toList();
        int payable = scope.stream().mapToInt(line -> line.item.getPayPrice()).sum();
        int amount = getCouponPrice(coupon, payable);
        return amount > 0 ? new CouponMatch(scope, amount, null) : CouponMatch.excluded("适用商品已无可抵扣金额");
    }

    private boolean matchesScope(CouponRespDTO coupon, OrderItem item) {
        if (CouponTypeEnum.isExchange(coupon.getCouponType())) {
            return Objects.equals(coupon.getExchangeSpuId(), item.getSpuId())
                    && Objects.equals(coupon.getExchangeSkuId(), item.getSkuId());
        }
        if (PromotionProductScopeEnum.isAll(coupon.getProductScope())) {
            return CouponGeneralProductScopeEnum.matches(coupon.getGeneralProductScope(),
                    coupon.getProductScopeValues(), item.getSpuId());
        }
        if (PromotionProductScopeEnum.SPU.getScope().equals(coupon.getProductScope())) {
            return coupon.getProductScopeValues().contains(item.getSpuId());
        }
        if (PromotionProductScopeEnum.CATEGORY.getScope().equals(coupon.getProductScope())) {
            return coupon.getProductScopeValues().contains(item.getCategoryId());
        }
        return true;
    }

    private int getCouponPrice(CouponRespDTO coupon, int payable) {
        if (PromotionDiscountTypeEnum.PRICE.getType().equals(coupon.getDiscountType())) {
            return Math.min(coupon.getDiscountPrice(), payable);
        }
        if (PromotionDiscountTypeEnum.PERCENT.getType().equals(coupon.getDiscountType())) {
            int amount = payable - (int) ((long) payable * coupon.getDiscountPercent() / 100);
            return coupon.getDiscountLimitPrice() == null ? amount : Math.min(amount, coupon.getDiscountLimitPrice());
        }
        throw new IllegalArgumentException("优惠券的优惠类型不正确");
    }

    private static class CouponLine {
        final OrderItem item;
        final int thresholdPrice;
        final boolean originalPrice;
        int unitsLeft;

        CouponLine(OrderItem item) {
            this.item = item;
            this.thresholdPrice = item.getPayPrice();
            this.originalPrice = Objects.requireNonNullElse(item.getDiscountPrice(), 0) == 0
                    && Objects.requireNonNullElse(item.getVipPrice(), 0) == 0;
            this.unitsLeft = item.getCount();
        }

        int exchangePrice() {
            return (int) (((long) item.getPayPrice() + unitsLeft - 1) / unitsLeft);
        }
    }

    private record CouponMatch(List<CouponLine> lines, int amount, String reason) {
        static CouponMatch excluded(String reason) {
            return new CouponMatch(List.of(), 0, reason);
        }
    }
}
