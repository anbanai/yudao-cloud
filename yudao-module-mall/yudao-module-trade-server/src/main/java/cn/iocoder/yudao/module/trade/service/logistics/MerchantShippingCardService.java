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
import org.springframework.dao.DuplicateKeyException;
import cn.hutool.core.util.StrUtil;
import cn.iocoder.yudao.module.trade.controller.merchant.logistics.vo.ShippingCardUpdateReqVO;
import cn.iocoder.yudao.module.trade.dal.dataobject.delivery.DeliveryExpressTemplateDO;
import cn.iocoder.yudao.module.trade.dal.mysql.delivery.DeliveryExpressTemplateMapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import cn.iocoder.yudao.framework.common.exception.ServiceException;
import java.util.List;
import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.module.trade.enums.ErrorCodeConstants.TRADE_MERCHANT_SF_CONFIG_INVALID;

@Service
@RequiredArgsConstructor
public class MerchantShippingCardService {
    private final MerchantShippingCardMapper mapper;
    private final DeliveryExpressTemplateMapper templates;
    private final TradeLogisticsAccountMapper accounts;
    private final TradeLogisticsPrintDeviceMapper devices;
    private final SfOpenApiClient sf;

    @Value("${yudao.trade.logistics.sf.channel-code:}")
    private String channelCode;

    public List<ShippingCardRespVO> list(Long merchantId) {
        return mapper.selectList(MerchantShippingCardDO::getMerchantId, merchantId).stream()
                .map(MerchantShippingCardService::view).toList();
    }

    public ShippingCardRespVO create(Long merchantId, ShippingCardCreateReqVO request) {
        validateDevice(merchantId, request.getDefaultDeviceId());
        var card = BeanUtils.toBean(request, MerchantShippingCardDO.class);
        card.setMerchantId(merchantId).setStatus("PENDING");
        try {
            mapper.insert(card);
        } catch (DuplicateKeyException ex) {
            throw exception(TRADE_MERCHANT_SF_CONFIG_INVALID, "此月结卡已登记，请在列表中核验");
        }
        return view(refresh(card));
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
        BeanUtils.copyProperties(request, card);
        mapper.updateById(card);
        templates.update(null, new LambdaUpdateWrapper<DeliveryExpressTemplateDO>()
                .eq(DeliveryExpressTemplateDO::getMerchantId, merchantId)
                .eq(DeliveryExpressTemplateDO::getBillingCardId, id)
                .set(DeliveryExpressTemplateDO::getSenderCity, card.getSenderCity()));
        return view(refresh(card));
    }

    public ShippingCardRespVO confirm(Long merchantId, Long id) {
        return view(refresh(get(merchantId, id)));
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW, noRollbackFor = ServiceException.class)
    public MerchantShippingCardDO confirmForSelection(Long merchantId, Long id) {
        return check(refresh(get(merchantId, id)));
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW, noRollbackFor = ServiceException.class)
    public void requireAuthorization(Long merchantId, Long id, TradeLogisticsAccountDO account) {
        check(refresh(get(merchantId, id), account));
    }

    public MerchantShippingCardDO requireEnabled(Long merchantId, Long id) {
        return check(get(merchantId, id));
    }

    private MerchantShippingCardDO get(Long merchantId, Long id) {
        var card = id == null ? null : mapper.selectById(id);
        if (card == null || merchantId == null || !merchantId.equals(card.getMerchantId())) {
            throw exception(TRADE_MERCHANT_SF_CONFIG_INVALID, "月结卡不属于该商家");
        }
        return card;
    }

    private static MerchantShippingCardDO check(MerchantShippingCardDO card) {
        if (!"VERIFIED".equals(card.getStatus())) {
            throw exception(TRADE_MERCHANT_SF_CONFIG_INVALID, card.getVerificationMessage() == null
                    ? "请先核验该卡的顺丰授权" : card.getVerificationMessage());
        }
        return card;
    }

    private MerchantShippingCardDO refresh(MerchantShippingCardDO card) {
        return refresh(card, accounts.selectDefaultEnabled());
    }

    private MerchantShippingCardDO refresh(MerchantShippingCardDO card, TradeLogisticsAccountDO account) {
        boolean verified = false;
        String message = "请配置顺丰渠道编码及默认开放平台账号后重试";
        if (account != null && channelCode != null && !channelCode.isBlank()) {
            var request = JsonNodeFactory.instance.objectNode().put("channelCode", channelCode)
                    .put("userID", card.getMerchantId().toString()).put("customerNO", card.getMonthlyCard());
            try {
                var result = sf.invoke(account, SfOpenApiClient.CARD_AUTHORIZATION_QUERY, request);
                verified = result.path("success").isBoolean() && result.path("success").booleanValue()
                        && result.path("obj").isBoolean() && result.path("obj").booleanValue();
                message = verified ? "顺丰已确认认证" : "请在顺丰开放平台控制台的应用详情中绑定月结，完成授权后重新核验";
            } catch (SfApiException ex) {
                message = "顺丰授权核验失败，请检查渠道权限后重试";
            }
        }
        if (verified && (card.getDefaultDeviceId() == null || StrUtil.hasBlank(card.getSenderName(),
                card.getSenderPhone(), card.getSenderProvince(), card.getSenderCity(), card.getSenderDistrict(), card.getSenderAddress()))) {
            verified = false;
            message = "顺丰已确认认证，请补全本卡的发件地址和默认工作站";
        }
        card.setStatus(verified ? "VERIFIED" : "PENDING").setVerificationMessage(message);
        mapper.updateById(new MerchantShippingCardDO().setId(card.getId()).setStatus(card.getStatus())
                .setVerificationMessage(message));
        return card;
    }

    private static ShippingCardRespVO view(MerchantShippingCardDO card) {
        String number = card.getMonthlyCard();
        return BeanUtils.toBean(card, ShippingCardRespVO.class)
                .setMaskedMonthlyCard(number == null ? "" : "****" + number.substring(Math.max(0, number.length() - 4)));
    }
}
