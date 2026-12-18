package cn.iocoder.yudao.module.trade.service.logistics;

import cn.hutool.core.util.StrUtil;
import cn.iocoder.yudao.framework.common.util.object.BeanUtils;
import cn.iocoder.yudao.module.trade.controller.merchant.logistics.vo.ShippingCardCreateReqVO;
import cn.iocoder.yudao.module.trade.controller.merchant.logistics.vo.ShippingCardDefaultsSaveReqVO;
import cn.iocoder.yudao.module.trade.controller.merchant.logistics.vo.ShippingCardOptionsRespVO;
import cn.iocoder.yudao.module.trade.controller.merchant.logistics.vo.ShippingCardRespVO;
import cn.iocoder.yudao.module.trade.controller.merchant.logistics.vo.ShippingCardReturnSaveReqVO;
import cn.iocoder.yudao.module.trade.controller.merchant.logistics.vo.ShippingCardUpdateReqVO;
import cn.iocoder.yudao.module.trade.dal.dataobject.delivery.DeliveryExpressTemplateDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.logistics.MerchantShippingCardDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.logistics.TradeLogisticsAccountDO;
import cn.iocoder.yudao.module.trade.dal.mysql.delivery.DeliveryExpressTemplateMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.logistics.MerchantShippingCardMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.logistics.TradeLogisticsAccountMapper;
import cn.iocoder.yudao.module.trade.enums.logistics.SfProductCodes;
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
    private final TradeLogisticsAccountMapper accounts;
    private final SfLabelTemplateResolver labelTemplates;

    public List<ShippingCardRespVO> list(Long merchantId) {
        return mapper.selectByMerchantId(merchantId).stream()
                .map(MerchantShippingCardService::view).toList();
    }

    public List<ShippingCardRespVO> listForMerchant(Long merchantId) {
        List<ShippingCardRespVO> cards = list(merchantId);
        if (cards.isEmpty()) return cards;
        var account = accounts.selectDefaultEnabled();
        var paperSpecs = labelTemplates.supportedPaperSpecs(account);
        return cards.stream().map(card -> withCarrierDefaults(card, account, paperSpecs)).toList();
    }

    private ShippingCardRespVO merchantView(MerchantShippingCardDO card) {
        var account = accounts.selectDefaultEnabled();
        return withCarrierDefaults(view(card), account, labelTemplates.supportedPaperSpecs(account));
    }

    private static ShippingCardRespVO withCarrierDefaults(ShippingCardRespVO card,
                                                           TradeLogisticsAccountDO account,
                                                           List<String> paperSpecs) {
        card.setSupportedPaperSpecs(paperSpecs);
        if (account == null) return card;
        if (card.getDefaultWeightKg() == null) card.setDefaultWeightKg(account.getDefaultWeightKg());
        if (card.getPaperWidthMm() == null) {
            card.setPaperWidthMm(account.getPaperWidthMm()).setPaperHeightMm(account.getPaperHeightMm())
                    .setDpi(account.getDpi());
        }
        return card;
    }

    public ShippingCardOptionsRespVO getCreateOptions() {
        var account = accounts.selectDefaultEnabled();
        var paperSpecs = labelTemplates.supportedPaperSpecs(account);
        return account == null ? new ShippingCardOptionsRespVO(null, null, null, null, paperSpecs)
                : new ShippingCardOptionsRespVO(account.getDefaultWeightKg(), account.getPaperWidthMm(),
                        account.getPaperHeightMm(), account.getDpi(), paperSpecs);
    }

    @Transactional
    public ShippingCardRespVO create(Long merchantId, ShippingCardCreateReqVO request) {
        var card = BeanUtils.toBean(request, MerchantShippingCardDO.class)
                .setMerchantId(merchantId).setReturnSameAsSender(true).setReturnServiceCode(SfProductCodes.STANDARD);
        validateServiceCode(card.getServiceCode());
        if (request.getDefaults() != null) {
            applyDefaults(card, request.getDefaults());
        }
        if (request.getReturns() != null) {
            applyReturns(card, request.getReturns());
        }
        try {
            mapper.insert(card);
        } catch (DuplicateKeyException ex) {
            throw exception(TRADE_MERCHANT_SF_CONFIG_INVALID, "此月结卡已登记，请在列表中选用或编辑");
        }
        return merchantView(card);
    }

    @Transactional
    public ShippingCardRespVO update(Long merchantId, Long id, ShippingCardUpdateReqVO request) {
        MerchantShippingCardDO card = get(merchantId, id);
        validateServiceCode(request.getServiceCode());
        MerchantShippingCardDO update = BeanUtils.toBean(request, MerchantShippingCardDO.class).setId(id);
        if (request.getDefaults() != null) {
            applyDefaults(update, request.getDefaults());
        }
        BeanUtils.copyProperties(request, card);
        if (request.getDefaults() != null) {
            card.setDefaultWeightKg(update.getDefaultWeightKg());
            if (update.getPaperWidthMm() != null) {
                card.setPaperWidthMm(update.getPaperWidthMm()).setPaperHeightMm(update.getPaperHeightMm())
                        .setDpi(update.getDpi());
            }
        }
        if (request.getReturns() != null) {
            applyReturns(card, request.getReturns());
        }
        mapper.updateById(update);
        if (request.getReturns() != null) {
            writeReturns(card, request.getReturns().returnServiceCode());
        }
        templates.update(null, new LambdaUpdateWrapper<DeliveryExpressTemplateDO>()
                .eq(DeliveryExpressTemplateDO::getMerchantId, merchantId)
                .eq(DeliveryExpressTemplateDO::getBillingCardId, id)
                .set(DeliveryExpressTemplateDO::getSenderCity, card.getSenderCity()));
        return merchantView(card);
    }

    public void saveDefaults(Long merchantId, Long id, ShippingCardDefaultsSaveReqVO request) {
        get(merchantId, id);
        MerchantShippingCardDO update = new MerchantShippingCardDO().setId(id);
        applyDefaults(update, request);
        mapper.updateById(update);
    }

    private static void validateServiceCode(String serviceCode) {
        if (!SfProductCodes.isShippingProduct(serviceCode)) {
            throw exception(TRADE_MERCHANT_SF_CONFIG_INVALID, "请选择有效的顺丰发货产品");
        }
    }

    private void applyDefaults(MerchantShippingCardDO card, ShippingCardDefaultsSaveReqVO request) {
        card.setDefaultWeightKg(request.defaultWeightKg());
        if (request.paperWidthMm() != null || request.paperHeightMm() != null || request.dpi() != null) {
            labelTemplates.requireTemplate(accounts.selectDefaultEnabled(),
                    request.paperWidthMm(), request.paperHeightMm(), request.dpi());
            card.setPaperWidthMm(request.paperWidthMm()).setPaperHeightMm(request.paperHeightMm())
                    .setDpi(request.dpi());
        }
    }

    public void saveReturns(Long merchantId, Long id, ShippingCardReturnSaveReqVO request) {
        MerchantShippingCardDO card = get(merchantId, id);
        applyReturns(card, request);
        writeReturns(card, request.returnServiceCode());
    }

    private static void applyReturns(MerchantShippingCardDO card, ShippingCardReturnSaveReqVO request) {
        if (request.returnServiceCode() != null) {
            if (!SfProductCodes.isReturnProduct(request.returnServiceCode())) {
                throw exception(TRADE_MERCHANT_SF_CONFIG_INVALID, "请选择有效的退货新单产品");
            }
            card.setReturnServiceCode(request.returnServiceCode());
        }
        boolean sameAsSender = Boolean.TRUE.equals(request.returnSameAsSender());
        String name = StrUtil.trim(request.returnName());
        String phone = StrUtil.trim(request.returnPhone());
        String province = StrUtil.trim(request.returnProvince());
        String city = StrUtil.trim(request.returnCity());
        String district = StrUtil.trim(request.returnDistrict());
        String address = StrUtil.trim(request.returnAddress());
        if (!sameAsSender && (StrUtil.hasBlank(name, phone, province, city, district, address)
                || !phone.matches("^1[0-9]{10}$"))) {
            throw exception(TRADE_MERCHANT_SF_CONFIG_INVALID, "请填写完整的售后仓地址、收件人和11位手机号");
        }
        card.setReturnSameAsSender(sameAsSender)
                .setReturnName(sameAsSender ? null : name).setReturnPhone(sameAsSender ? null : phone)
                .setReturnProvince(sameAsSender ? null : province).setReturnCity(sameAsSender ? null : city)
                .setReturnDistrict(sameAsSender ? null : district).setReturnAddress(sameAsSender ? null : address);
    }

    private void writeReturns(MerchantShippingCardDO card, String returnServiceCode) {
        mapper.update(null, new LambdaUpdateWrapper<MerchantShippingCardDO>()
                .eq(MerchantShippingCardDO::getId, card.getId())
                .eq(MerchantShippingCardDO::getMerchantId, card.getMerchantId())
                // 旧客户端仅提交退货地址，不修改已选产品。
                .set(returnServiceCode != null, MerchantShippingCardDO::getReturnServiceCode, returnServiceCode)
                .set(MerchantShippingCardDO::getReturnSameAsSender, card.getReturnSameAsSender())
                .set(MerchantShippingCardDO::getReturnName, card.getReturnName())
                .set(MerchantShippingCardDO::getReturnPhone, card.getReturnPhone())
                .set(MerchantShippingCardDO::getReturnProvince, card.getReturnProvince())
                .set(MerchantShippingCardDO::getReturnCity, card.getReturnCity())
                .set(MerchantShippingCardDO::getReturnDistrict, card.getReturnDistrict())
                .set(MerchantShippingCardDO::getReturnAddress, card.getReturnAddress()));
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
            throw exception(TRADE_MERCHANT_SF_CONFIG_INVALID, "请补全月结卡的寄件资料");
        }
        return card;
    }

    private static boolean hasShippingDetails(MerchantShippingCardDO card) {
        return !StrUtil.hasBlank(card.getMonthlyCard(), card.getSenderName(),
                card.getSenderPhone(), card.getSenderProvince(), card.getSenderCity(), card.getSenderDistrict(),
                card.getSenderAddress());
    }

    MerchantShippingCardDO get(Long merchantId, Long id) {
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
