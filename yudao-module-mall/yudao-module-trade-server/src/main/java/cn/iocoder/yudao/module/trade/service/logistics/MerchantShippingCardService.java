package cn.iocoder.yudao.module.trade.service.logistics;

import cn.hutool.core.util.StrUtil;
import cn.iocoder.yudao.framework.common.util.object.BeanUtils;
import cn.iocoder.yudao.module.trade.controller.merchant.logistics.vo.ShippingCardCreateReqVO;
import cn.iocoder.yudao.module.trade.controller.merchant.logistics.vo.ShippingCardRespVO;
import cn.iocoder.yudao.module.trade.controller.merchant.logistics.vo.ShippingCardUpdateReqVO;
import cn.iocoder.yudao.module.trade.dal.dataobject.delivery.DeliveryExpressTemplateDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.logistics.MerchantShippingCardDO;
import cn.iocoder.yudao.module.trade.dal.mysql.delivery.DeliveryExpressTemplateMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.logistics.MerchantShippingCardMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.logistics.TradeLogisticsPrintDeviceMapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.module.trade.enums.ErrorCodeConstants.TRADE_MERCHANT_SF_CONFIG_INVALID;

@Service
@RequiredArgsConstructor
public class MerchantShippingCardService {

    private final MerchantShippingCardMapper mapper;
    private final DeliveryExpressTemplateMapper templates;
    private final TradeLogisticsPrintDeviceMapper devices;

    public List<ShippingCardRespVO> list(Long merchantId) {
        return mapper.selectByMerchantId(merchantId).stream()
                .map(MerchantShippingCardService::view).toList();
    }

    public ShippingCardRespVO create(Long merchantId, ShippingCardCreateReqVO request) {
        validateDevice(merchantId, request.getDefaultDeviceId());
        var card = BeanUtils.toBean(request, MerchantShippingCardDO.class).setMerchantId(merchantId);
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

    private static ShippingCardRespVO view(MerchantShippingCardDO card) {
        String number = card.getMonthlyCard();
        return BeanUtils.toBean(card, ShippingCardRespVO.class)
                .setShippingDetailsComplete(hasShippingDetails(card))
                .setMaskedMonthlyCard(number == null ? "" : "****" + number.substring(Math.max(0, number.length() - 4)));
    }
}
