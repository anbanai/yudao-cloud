package cn.iocoder.yudao.module.pay.framework.pay.core.client.impl.yeepay;

import cn.iocoder.yudao.framework.common.util.json.JsonUtils;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** 合单支付通知和查询共同使用支付前冻结的子单身份、金额。 */
public final class YeepayCombinedOrderValidator {

    private YeepayCombinedOrderValidator() {
    }

    public static List<Map<String, Object>> validate(Map<String, Object> response, String orderId,
                                                    String parentMerchantNo, Integer amount, String snapshot) {
        if (!Objects.equals(orderId, response.get("orderId"))
                || !Objects.equals(parentMerchantNo, response.get("parentMerchantNo"))) {
            throw new IllegalArgumentException("易宝合单主单号或平台商编与原快照不一致");
        }
        List<Map> expected = JsonUtils.parseArray(snapshot, Map.class);
        Object raw = response.get("subOrderInfoList");
        if (expected == null || expected.isEmpty() || !(raw instanceof List<?> children)
                || children.size() != expected.size()) {
            throw new IllegalArgumentException("易宝合单子单数量与原快照不一致");
        }
        Map<Object, Map> remaining = new HashMap<>();
        for (Map child : expected) {
            if (child.get("orderId") == null || remaining.put(child.get("orderId"), child) != null) {
                throw new IllegalArgumentException("易宝合单快照缺少唯一子单号");
            }
        }
        long total = 0;
        List<Map<String, Object>> result = new ArrayList<>();
        for (Object item : children) {
            if (!(item instanceof Map<?, ?> child)) {
                throw new IllegalArgumentException("易宝合单子单格式错误");
            }
            Map original = remaining.remove(child.get("orderId"));
            int childAmount = cents(child.get("orderAmount"));
            if (original == null || !Objects.equals(original.get("merchantNo"), child.get("merchantNo"))
                    || childAmount != cents(original.get("orderAmount"))) {
                throw new IllegalArgumentException("易宝合单子单商编、订单号或金额与原快照不一致");
            }
            total += childAmount;
            Map<String, Object> validated = new HashMap<>();
            child.forEach((key, value) -> validated.put(String.valueOf(key), value));
            result.add(validated);
        }
        if (amount == null || total != amount || response.containsKey("orderAmount")
                && cents(response.get("orderAmount")) != amount) {
            throw new IllegalArgumentException("易宝合单总金额与原快照不一致");
        }
        return result;
    }

    private static int cents(Object value) {
        try {
            int amount = new BigDecimal(String.valueOf(value)).movePointRight(2).intValueExact();
            if (amount <= 0) throw new IllegalArgumentException("易宝合单金额必须大于零");
            return amount;
        } catch (NumberFormatException | ArithmeticException ex) {
            throw new IllegalArgumentException("易宝合单金额不是有效整数分", ex);
        }
    }
}
