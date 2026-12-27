package cn.iocoder.yudao.module.trade.controller.admin.order;

import cn.hutool.core.util.StrUtil;
import cn.iocoder.yudao.framework.common.enums.TerminalEnum;
import cn.iocoder.yudao.framework.ip.core.utils.AreaUtils;
import cn.iocoder.yudao.module.trade.controller.admin.order.vo.TradeOrderExcelVO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderItemDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderSubDO;
import cn.iocoder.yudao.module.trade.enums.order.TradeOrderStatusEnum;
import cn.iocoder.yudao.module.trade.enums.order.TradeOrderTypeEnum;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;

final class TradeOrderExcelAssembler {

    private TradeOrderExcelAssembler() {
    }

    static List<TradeOrderExcelVO> assemble(List<TradeOrderDO> orders, List<TradeOrderItemDO> orderItems,
                                            List<TradeOrderSubDO> subOrders) {
        Map<Long, List<TradeOrderItemDO>> itemsByOrderId = new HashMap<>();
        for (TradeOrderItemDO item : orderItems) {
            itemsByOrderId.computeIfAbsent(item.getOrderId(), ignored -> new ArrayList<>()).add(item);
        }
        Map<Long, TradeOrderSubDO> subOrderMap = new HashMap<>();
        for (TradeOrderSubDO subOrder : subOrders) {
            subOrderMap.put(subOrder.getId(), subOrder);
        }

        List<TradeOrderExcelVO> rows = new ArrayList<>();
        for (TradeOrderDO order : orders) {
            List<TradeOrderItemDO> items = itemsByOrderId.get(order.getId());
            if (items == null || items.isEmpty()) {
                rows.add(convert(order, null, null));
                continue;
            }
            for (TradeOrderItemDO item : items) {
                rows.add(convert(order, item, subOrderMap.get(item.getSubOrderId())));
            }
        }
        return rows;
    }

    private static TradeOrderExcelVO convert(TradeOrderDO order, TradeOrderItemDO item, TradeOrderSubDO subOrder) {
        TradeOrderExcelVO row = new TradeOrderExcelVO();
        row.setNo(order.getNo());
        row.setStatus(enumName(TradeOrderStatusEnum.values(), order.getStatus(), TradeOrderStatusEnum::getStatus,
                TradeOrderStatusEnum::getName));
        row.setType(enumName(TradeOrderTypeEnum.values(), order.getType(), TradeOrderTypeEnum::getType,
                TradeOrderTypeEnum::getName));
        row.setTerminal(enumName(TerminalEnum.values(), order.getTerminal(), TerminalEnum::getTerminal,
                TerminalEnum::getName));
        row.setMerchantName(subOrder == null ? item == null ? null : item.getMerchantName() : subOrder.getMerchantName());
        row.setSubOrderNo(subOrder == null ? null : subOrder.getNo());
        row.setShippingCardName(subOrder == null ? null : subOrder.getShippingCardName());
        row.setCreateTime(order.getCreateTime());
        row.setStoreDiscountMethod(getStoreDiscountMethod(item));
        row.setReceiverMobile(order.getReceiverMobile());
        row.setReceiverName(order.getReceiverName());
        row.setReceiverAddress(getReceiverAddress(order));
        row.setUserRemark(order.getUserRemark());
        row.setUserId(order.getUserId());
        row.setMerchantRemark(subOrder == null ? null : subOrder.getMerchantRemark());
        if (item != null) {
            row.setSpuName(item.getSpuName());
            row.setSkuId(item.getSkuId());
            row.setProductProperties(formatProperties(item.getProperties()));
            row.setProductCount(item.getCount());
            row.setProductPrice(item.getPrice());
        }
        return row;
    }

    private static <E> String enumName(E[] values, Integer value, Function<E, Integer> valueGetter,
                                       Function<E, String> nameGetter) {
        if (value == null) {
            return null;
        }
        return java.util.Arrays.stream(values).filter(item -> Objects.equals(valueGetter.apply(item), value))
                .map(nameGetter).findFirst().orElse(value.toString());
    }

    private static String getReceiverAddress(TradeOrderDO order) {
        String areaName = order.getReceiverAreaId() == null ? null : AreaUtils.format(order.getReceiverAreaId());
        String detailAddress = order.getReceiverDetailAddress();
        if (StrUtil.isBlank(areaName)) {
            return detailAddress;
        }
        if (StrUtil.isBlank(detailAddress)) {
            return areaName;
        }
        return areaName + " " + detailAddress;
    }

    private static String getStoreDiscountMethod(TradeOrderItemDO item) {
        if (item == null) {
            return null;
        }
        List<String> methods = new ArrayList<>();
        if (isPositive(item.getCouponPrice())) {
            methods.add("优惠券");
        }
        if (isPositive(item.getDiscountPrice())) {
            methods.add("活动优惠");
        }
        if (isPositive(item.getPointPrice())) {
            methods.add("积分抵扣");
        }
        if (isPositive(item.getVipPrice())) {
            methods.add("会员折扣");
        }
        return methods.isEmpty() ? null : String.join("、", methods);
    }

    private static boolean isPositive(Integer amount) {
        return amount != null && amount > 0;
    }

    private static String formatProperties(List<TradeOrderItemDO.Property> properties) {
        if (properties == null || properties.isEmpty()) {
            return null;
        }
        List<String> values = properties.stream().filter(Objects::nonNull).map(property -> {
            String name = StrUtil.blankToDefault(property.getPropertyName(), "");
            String value = StrUtil.blankToDefault(property.getValueName(), "");
            if (name.isEmpty()) {
                return value;
            }
            return value.isEmpty() ? name : name + ":" + value;
        }).filter(StrUtil::isNotBlank).toList();
        return values.isEmpty() ? null : String.join("；", values);
    }

}
