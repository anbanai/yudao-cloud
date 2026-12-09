package cn.iocoder.yudao.module.pay.service.order;

import cn.hutool.core.util.StrUtil;
import cn.iocoder.yudao.module.pay.api.order.dto.PayWechatShippingOrderRespDTO;
import cn.iocoder.yudao.module.pay.dal.dataobject.payfund.PayFundDetailDO;
import cn.iocoder.yudao.module.pay.dal.dataobject.payfund.PayFundOrderDO;
import cn.iocoder.yudao.module.pay.enums.order.PayOrderStatusEnum;
import cn.iocoder.yudao.module.pay.framework.pay.core.client.dto.order.PayOrderRespDTO;
import cn.iocoder.yudao.module.pay.framework.pay.core.client.impl.yeepay.YeepayCombinedOrderValidator;

import java.util.List;
import java.util.Map;
import java.util.Objects;

/** 将已校验的易宝报文转为微信发货订单标识。商城使用微信查单再次核对。 */
final class YeepayWechatShippingOrder {

    private YeepayWechatShippingOrder() {
    }

    @SuppressWarnings("unchecked")
    static PayWechatShippingOrderRespDTO resolve(PayFundOrderDO fundOrder, int merchantCount, PayFundDetailDO detail,
                                                String payer, PayOrderRespDTO response, String confirmedField) {
        if (response == null || !PayOrderStatusEnum.isSuccess(response.getStatus())
                || !(response.getRawData() instanceof Map<?, ?> raw)) {
            return null;
        }
        String appId = text(raw, "appId");
        String reportedPayer = StrUtil.blankToDefault(text(raw, "openId"), text(raw, "userId"));
        if (appId != null && !Objects.equals(appId, fundOrder.getWxAppId())
                || reportedPayer != null && !Objects.equals(reportedPayer, payer)) {
            return null;
        }
        Object shape = raw.get("wxOrderCombined");
        Map<?, ?> main = raw;
        Map<?, ?> sub = Map.of();
        boolean combined = Boolean.TRUE.equals(shape);
        boolean sharedPayment = false;
        if (combined || merchantCount > 1) {
            // 易宝商家子单与微信支付单不是一一对应。
            if (StrUtil.isBlank(fundOrder.getCombineSubOrderDetail())
                    || shape == null && (!"OPR00000".equals(raw.get("code")) || raw.get("subOrderInfoList") == null)
                    || shape != null && !(shape instanceof Boolean)) {
                return null;
            }
            List<Map<String, Object>> children = YeepayCombinedOrderValidator.validate((Map<String, Object>) raw,
                    fundOrder.getPayOrderNo(), fundOrder.getParentMerchantNo(), fundOrder.getAmount(),
                    fundOrder.getCombineSubOrderDetail());
            sub = children.stream().filter(row -> Objects.equals(row.get("orderId"), detail.getNo()))
                    .findFirst().orElse(Map.of());
            if (sub.isEmpty()) {
                return null;
            }
            if (shape == null) {
                String channelOrderId = text(sub, "channelOrderId");
                if (channelOrderId == null || children.size() != merchantCount || children.stream().anyMatch(row ->
                        !"WECHAT".equals(row.get("channel")) || !"MINI_PROGRAM".equals(row.get("payWay"))
                                || !"SUCCESS".equals(row.get("status")) || !channelOrderId.equals(text(row, "channelOrderId")))) {
                    return null;
                }
                sharedPayment = true;
            }
            if (!combined) {
                main = sub;
            }
        }
        String transactionId = sharedPayment ? text(main, "channelOrderId") : transactionId(main, confirmedField);
        String merchantId = text(main, "wxMchId");
        String merchantTradeNo = text(main, "wxOutTradeNo");
        if (transactionId == null && (merchantId == null || merchantTradeNo == null)
                && shape == null && merchantCount == 1) {
            transactionId = singleMerchantCombineTransactionId(fundOrder, detail, payer, (Map<String, Object>) raw);
        }
        String childTransactionId = transactionId(sub, confirmedField);
        String childMerchantId = text(sub, "wxMchId");
        String childMerchantTradeNo = text(sub, "wxOutTradeNo");

        if (combined && (transactionId == null || childTransactionId == null)
                && (merchantId == null || merchantTradeNo == null || childMerchantId == null || childMerchantTradeNo == null)) {
            return null;
        }
        if (transactionId == null && (merchantId == null || merchantTradeNo == null)) {
            return null;
        }
        PayWechatShippingOrderRespDTO result = new PayWechatShippingOrderRespDTO();
        result.setAppId(fundOrder.getWxAppId());
        result.setPayerOpenId(payer);
        result.setCombined(combined);
        result.setSharedPaymentDetailCount(sharedPayment ? merchantCount : 0);
        result.setTransactionId(transactionId);
        result.setMerchantId(merchantId);
        result.setMerchantTradeNo(merchantTradeNo);
        if (combined) {
            result.setChildTransactionId(childTransactionId);
            result.setChildMerchantId(childMerchantId);
            result.setChildMerchantTradeNo(childMerchantTradeNo);
        }
        return result;
    }

    private static String singleMerchantCombineTransactionId(PayFundOrderDO fundOrder, PayFundDetailDO detail,
                                                              String payer, Map<String, Object> raw) {
        // 易宝单商家合单查询的付款人交易号与子单渠道交易号一致时，按单笔微信支付单处理。
        if (!"OPR00000".equals(raw.get("code")) || StrUtil.isBlank(fundOrder.getCombineSubOrderDetail())
                || !(raw.get("payerInfo") instanceof Map<?, ?> payerInfo)
                || !Objects.equals(fundOrder.getWxAppId(), text(payerInfo, "appID"))
                || !Objects.equals(payer, text(payerInfo, "userID"))) {
            return null;
        }
        String channelTrxId = text(payerInfo, "channelTrxId");
        if (channelTrxId == null) {
            return null;
        }
        List<Map<String, Object>> children = YeepayCombinedOrderValidator.validate(raw,
                fundOrder.getPayOrderNo(), fundOrder.getParentMerchantNo(), fundOrder.getAmount(),
                fundOrder.getCombineSubOrderDetail());
        if (children.size() != 1) {
            return null;
        }
        Map<String, Object> child = children.get(0);
        return Objects.equals(detail.getNo(), child.get("orderId")) && "WECHAT".equals(child.get("channel"))
                && "MINI_PROGRAM".equals(child.get("payWay")) && channelTrxId.equals(text(child, "channelOrderId"))
                ? channelTrxId : null;
    }

    private static String transactionId(Map<?, ?> data, String confirmedField) {
        String id = StrUtil.blankToDefault(text(data, "wxTransactionId"), text(data, "transaction_id"));
        // 易宝自身的订单号和通用 channelOrderNo 禁止作为微信支付单号。
        if (id == null && StrUtil.isNotBlank(confirmedField)
                && !List.of("uniqueOrderNo", "orderId", "channelOrderNo", "outTradeNo").contains(confirmedField)) {
            id = text(data, confirmedField);
        }
        return id;
    }

    private static String text(Map<?, ?> data, String key) {
        Object value = data.get(key);
        return value instanceof String string && StrUtil.isNotBlank(string) ? string : null;
    }

}
