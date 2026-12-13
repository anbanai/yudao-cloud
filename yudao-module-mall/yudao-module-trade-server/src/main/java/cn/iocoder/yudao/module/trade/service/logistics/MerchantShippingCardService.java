package cn.iocoder.yudao.module.trade.service.logistics;

import cn.iocoder.yudao.framework.common.util.object.BeanUtils;
import cn.iocoder.yudao.module.trade.controller.merchant.logistics.vo.ShippingCardCreateReqVO;
import cn.iocoder.yudao.module.trade.controller.merchant.logistics.vo.ShippingCardRespVO;
import cn.iocoder.yudao.module.trade.dal.dataobject.logistics.MerchantShippingCardDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.logistics.TradeLogisticsAccountDO;
import cn.iocoder.yudao.module.trade.dal.mysql.logistics.*;
import cn.iocoder.yudao.module.trade.framework.logistics.sf.SfOpenApiClient;
import cn.iocoder.yudao.module.trade.framework.logistics.sf.SfApiException;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.dao.DuplicateKeyException;
import cn.hutool.core.util.StrUtil;
import cn.iocoder.yudao.module.trade.controller.merchant.logistics.vo.ShippingCardUpdateReqVO;
import cn.iocoder.yudao.module.trade.dal.dataobject.delivery.DeliveryExpressTemplateDO;
import cn.iocoder.yudao.module.trade.dal.mysql.delivery.DeliveryExpressTemplateMapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import java.util.List;
import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.module.trade.enums.ErrorCodeConstants.TRADE_MERCHANT_SF_CONFIG_INVALID;

@Service
@RequiredArgsConstructor
public class MerchantShippingCardService {
    private static final String NOT_VERIFIED = "尚未核验，可按需手动查询，出单结果以顺丰下单接口为准。";
    private static final String VERIFICATION_UNAVAILABLE = "顺丰授权核验暂不可用，月结卡可正常配置，出单结果以顺丰下单接口为准。";

    private final MerchantShippingCardMapper mapper;
    private final DeliveryExpressTemplateMapper templates;
    private final TradeLogisticsAccountMapper accounts;
    private final TradeLogisticsPrintDeviceMapper devices;
    private final SfOpenApiClient sf;

    @Value("${yudao.trade.logistics.sf.channel-code:}")
    private String channelCode;

    public List<ShippingCardRespVO> list(Long merchantId) {
        return mapper.selectByMerchantId(merchantId).stream()
                .map(MerchantShippingCardService::view).toList();
    }

    public ShippingCardRespVO create(Long merchantId, ShippingCardCreateReqVO request) {
        validateDevice(merchantId, request.getDefaultDeviceId());
        var card = BeanUtils.toBean(request, MerchantShippingCardDO.class);
        card.setMerchantId(merchantId).setStatus("PENDING")
                .setVerificationMessage(NOT_VERIFIED);
        try {
            mapper.insert(card);
        } catch (DuplicateKeyException ex) {
            throw exception(TRADE_MERCHANT_SF_CONFIG_INVALID, "此月结卡已登记，请在列表中选用或编辑");
        }
        return view(card);
    }

    private void validateDevice(Long merchantId, Long deviceId) {
        var device = devices.selectByIdAndMerchantScope(deviceId, merchantId);
        if (device == null || !Integer.valueOf(0).equals(device.getStatus()) || device.getEnrollmentKey() != null) {
            throw exception(TRADE_MERCHANT_SF_CONFIG_INVALID, "请选择本商家可用的打印工作站");
        }
    }

    @Transactional
    public ShippingCardRespVO update(Long merchantId, Long id, ShippingCardUpdateReqVO request) {
        MerchantShippingCardDO card = get(merchantId, id);
        validateDevice(merchantId, request.getDefaultDeviceId());
        mapper.updateById(BeanUtils.toBean(request, MerchantShippingCardDO.class).setId(id));
        BeanUtils.copyProperties(request, card);
        templates.update(null, new LambdaUpdateWrapper<DeliveryExpressTemplateDO>()
                .eq(DeliveryExpressTemplateDO::getMerchantId, merchantId)
                .eq(DeliveryExpressTemplateDO::getBillingCardId, id)
                .set(DeliveryExpressTemplateDO::getSenderCity, card.getSenderCity()));
        return view(card);
    }

    public ShippingCardRespVO confirm(Long merchantId, Long id) {
        return view(refresh(get(merchantId, id)));
    }

    public MerchantShippingCardDO getForTemplateSelection(Long merchantId, Long id) {
        return requireShippingDetails(get(merchantId, id));
    }

    public MerchantShippingCardDO requireForUse(Long merchantId, Long id) {
        if (merchantId == null) {
            throw exception(TRADE_MERCHANT_SF_CONFIG_INVALID, "商品缺少所属商家");
        }
        if (id == null) {
            List<MerchantShippingCardDO> cards = mapper.selectByMerchantId(merchantId);
            if (cards.size() == 1) {
                return requireShippingDetails(cards.get(0));
            }
            String message = cards.isEmpty() ? "商家未登记顺丰月结卡" : "运费模板未绑定月结卡，请在模板中选择发货卡";
            throw exception(TRADE_MERCHANT_SF_CONFIG_INVALID, message);
        }
        return requireShippingDetails(get(merchantId, id));
    }

    private static MerchantShippingCardDO requireShippingDetails(MerchantShippingCardDO card) {
        if (!hasShippingDetails(card)) {
            throw exception(TRADE_MERCHANT_SF_CONFIG_INVALID, "请补全月结卡的寄件资料和默认工作站");
        }
        return card;
    }

    private static boolean hasShippingDetails(MerchantShippingCardDO card) {
        return card.getDefaultDeviceId() != null && !StrUtil.hasBlank(card.getMonthlyCard(), card.getSenderName(),
                card.getSenderPhone(), card.getSenderProvince(), card.getSenderCity(), card.getSenderDistrict(),
                card.getSenderAddress());
    }

    private MerchantShippingCardDO get(Long merchantId, Long id) {
        var card = id == null ? null : mapper.selectById(id);
        if (card == null || merchantId == null || !merchantId.equals(card.getMerchantId())) {
            throw exception(TRADE_MERCHANT_SF_CONFIG_INVALID, "月结卡不属于该商家");
        }
        return card;
    }

    private MerchantShippingCardDO refresh(MerchantShippingCardDO card) {
        TradeLogisticsAccountDO account = accounts.selectDefaultEnabled();
        boolean verified = false;
        String message = VERIFICATION_UNAVAILABLE;
        if (account != null && channelCode != null && !channelCode.isBlank()) {
            var request = JsonNodeFactory.instance.objectNode().put("channelCode", channelCode)
                    .put("userID", card.getMerchantId().toString()).put("customerNO", card.getMonthlyCard());
            try {
                var result = sf.invoke(account, SfOpenApiClient.CARD_AUTHORIZATION_QUERY, request);
                verified = result.path("success").isBoolean() && result.path("success").booleanValue()
                        && result.path("obj").isBoolean() && result.path("obj").booleanValue();
                message = verified ? "顺丰已确认认证" : "顺丰暂未确认月结授权，请核对月结卡授权，出单结果以顺丰下单接口为准。";
            } catch (SfApiException ex) {
                message = VERIFICATION_UNAVAILABLE;
            }
        }
        card.setStatus(verified ? "VERIFIED" : "PENDING").setVerificationMessage(message);
        mapper.updateById(new MerchantShippingCardDO().setId(card.getId()).setStatus(card.getStatus())
                .setVerificationMessage(message));
        return card;
    }

    private static String displayVerificationMessage(String message) {
        if ("尚未核验。核验通过后才能用于运费模板和打单。".equals(message)
                || "尚未核验，可在月结卡列表手动核验。未核验状态不影响使用。".equals(message)) {
            return NOT_VERIFIED;
        }
        if ("顺丰授权核验失败，请检查渠道权限后重试".equals(message)
                || "请配置顺丰渠道编码及默认开放平台账号后重试".equals(message)) {
            return VERIFICATION_UNAVAILABLE;
        }
        return message;
    }

    private static ShippingCardRespVO view(MerchantShippingCardDO card) {
        String number = card.getMonthlyCard();
        return BeanUtils.toBean(card, ShippingCardRespVO.class)
                .setVerificationMessage(displayVerificationMessage(card.getVerificationMessage()))
                .setShippingDetailsComplete(hasShippingDetails(card))
                .setMaskedMonthlyCard(number == null ? "" : "****" + number.substring(Math.max(0, number.length() - 4)));
    }
}
