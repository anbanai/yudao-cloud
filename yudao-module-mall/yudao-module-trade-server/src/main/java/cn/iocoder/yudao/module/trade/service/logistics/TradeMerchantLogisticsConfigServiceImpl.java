package cn.iocoder.yudao.module.trade.service.logistics;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.bean.copier.CopyOptions;
import cn.hutool.core.util.StrUtil;
import cn.iocoder.yudao.framework.common.util.object.BeanUtils;
import cn.iocoder.yudao.module.product.api.merchant.ProductMerchantApi;
import cn.iocoder.yudao.module.trade.controller.admin.logistics.vo.TradeMerchantLogisticsConfigRespVO;
import cn.iocoder.yudao.module.trade.controller.merchant.logistics.vo.MerchantSfLogisticsConfigRespVO;
import cn.iocoder.yudao.module.trade.controller.merchant.logistics.vo.MerchantSfLogisticsConfigSaveReqVO;
import cn.iocoder.yudao.module.trade.dal.dataobject.logistics.TradeMerchantLogisticsConfigDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.logistics.TradeLogisticsAccountDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderSubDO;
import cn.iocoder.yudao.module.trade.dal.mysql.logistics.TradeLogisticsAccountMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.logistics.TradeMerchantLogisticsConfigMapper;
import cn.iocoder.yudao.module.trade.enums.logistics.SfLabelSpec;
import cn.iocoder.yudao.module.trade.enums.logistics.SfProductCodes;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.module.trade.enums.ErrorCodeConstants.TRADE_MERCHANT_MONTHLY_CARD_NOT_CONFIGURED;
import static cn.iocoder.yudao.module.trade.enums.ErrorCodeConstants.TRADE_MERCHANT_SF_CONFIG_INVALID;

@Service
@RequiredArgsConstructor
public class TradeMerchantLogisticsConfigServiceImpl implements TradeMerchantLogisticsConfigService {

    private final TradeMerchantLogisticsConfigMapper configMapper;
    private final TradeLogisticsAccountMapper accountMapper;
    private final SfLabelTemplateResolver templates;
    private final ProductMerchantApi productMerchantApi;
    private final MerchantShippingCardService shippingCards;

    @Override
    public Map<Long, String> getDelegateMerchants() {
        var ids = configMapper.selectDelegateMerchantIds();
        return ids.isEmpty() ? Map.of() : productMerchantApi.getAvailableNames(ids).getCheckedData();
    }

    @Override
    public TradeMerchantLogisticsConfigDO getRequiredDelegateShippingConfig(Long merchantId) {
        var config = configMapper.selectByMerchantIdForUpdate(merchantId);
        if (config == null || !Boolean.TRUE.equals(config.getDelegateEnabled())) {
            throw exception(TRADE_MERCHANT_SF_CONFIG_INVALID, "所选店铺已关闭平台代发，请重新选择寄件店铺");
        }
        if (!Boolean.TRUE.equals(productMerchantApi.validateMerchantAvailable(merchantId).getCheckedData())) {
            throw exception(TRADE_MERCHANT_SF_CONFIG_INVALID, "所选代发店铺不可经营");
        }
        if (StrUtil.isBlank(config.getMonthlyCard())) {
            throw exception(TRADE_MERCHANT_MONTHLY_CARD_NOT_CONFIGURED, merchantId);
        }
        return validateShipping(config.setServiceCode(SfProductCodes.ECOMMERCE_STANDARD));
    }

    @Override
    public TradeMerchantLogisticsConfigRespVO get(Long merchantId) {
        TradeMerchantLogisticsConfigDO config = forDisplay(merchantId);
        return BeanUtils.toBean(config, TradeMerchantLogisticsConfigRespVO.class)
                .setMonthlyCardMasked(mask(config.getMonthlyCard())).setConfigured(configured(config));
    }

    @Override
    public List<String> getSupportedPaperSpecs() {
        return templates.supportedPaperSpecs(accountMapper.selectDefaultEnabled());
    }

    @Override
    public MerchantSfLogisticsConfigRespVO getForMerchant(Long merchantId) {
        TradeMerchantLogisticsConfigDO config = forDisplay(merchantId);
        return BeanUtils.toBean(config, MerchantSfLogisticsConfigRespVO.class)
                .setReturnSameAsSender(!Boolean.FALSE.equals(config.getReturnSameAsSender()))
                .setMonthlyCardMasked(mask(config.getMonthlyCard())).setConfigured(configured(config))
                .setShippingSettingsConfigured(shippingSettingsConfigured(config))
                .setSupportedPaperSpecs(templates.supportedPaperSpecs(accountMapper.selectDefaultEnabled()));
    }

    private TradeMerchantLogisticsConfigDO forDisplay(Long merchantId) {
        TradeMerchantLogisticsConfigDO config = configMapper.selectByMerchantId(merchantId);
        return config == null ? new TradeMerchantLogisticsConfigDO().setMerchantId(merchantId).setDelegateEnabled(false) : config;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void saveForMerchant(Long merchantId, MerchantSfLogisticsConfigSaveReqVO request) {
        TradeMerchantLogisticsConfigDO config = configMapper.selectByMerchantIdForUpdate(merchantId);
        if (config == null) {
            config = new TradeMerchantLogisticsConfigDO().setMerchantId(merchantId)
                    .setMonthlyCard("").setReturnSameAsSender(true);
        }
        BeanUtil.copyProperties(request, config, CopyOptions.create().setIgnoreNullValue(true)
                .setIgnoreProperties("monthlyCard"));
        if (StrUtil.isNotBlank(request.getMonthlyCard())) {
            config.setMonthlyCard(request.getMonthlyCard().trim());
        }
        if (Boolean.TRUE.equals(request.getDelegateEnabled()) && StrUtil.isBlank(config.getMonthlyCard())) {
            throw exception(TRADE_MERCHANT_MONTHLY_CARD_NOT_CONFIGURED, merchantId);
        }
        if (request.getPaperWidthMm() != null || request.getPaperHeightMm() != null || request.getDpi() != null) {
            templates.requireTemplate(accountMapper.selectDefaultEnabled(),
                    config.getPaperWidthMm(), config.getPaperHeightMm(), config.getDpi());
        }
        if (updatesReturnAddress(request) && Boolean.FALSE.equals(config.getReturnSameAsSender()) && !hasReturnAddress(config)) {
            throw exception(TRADE_MERCHANT_SF_CONFIG_INVALID, "请补全独立退货地址、收件人和手机号");
        }
        if (config.getId() == null) {
            configMapper.insert(config);
        } else {
            configMapper.updateById(config);
        }
    }

    @Override
    public TradeMerchantLogisticsConfigDO getRequiredShippingConfig(Long merchantId) {
        return validateShipping(requireBilledConfig(merchantId).setServiceCode(SfProductCodes.ECOMMERCE_STANDARD));
    }

    @Override
    public TradeMerchantLogisticsConfigDO getOriginConfig(TradeOrderSubDO origin, TradeLogisticsAccountDO account) {
        var card = shippingCards.get(origin.getMerchantId(), origin.getShippingCardId());
        TradeMerchantLogisticsConfigDO config = BeanUtils.toBean(card, TradeMerchantLogisticsConfigDO.class)
                .setServiceCode(card.getServiceCode())
                .setReturnServiceCode(card.getReturnServiceCode() == null ? SfProductCodes.STANDARD : card.getReturnServiceCode());
        // 发件人和计费卡使用成交时的快照，打印及退货设置从原卡读取。
        config.setMonthlyCard(origin.getMonthlyCard()).setSenderName(origin.getSenderName())
                .setSenderPhone(origin.getSenderPhone()).setSenderProvince(origin.getSenderProvince())
                .setSenderCity(origin.getSenderCity()).setSenderDistrict(origin.getSenderDistrict())
                .setSenderAddress(origin.getSenderAddress());
        if (account != null) {
            if (config.getDefaultWeightKg() == null) config.setDefaultWeightKg(account.getDefaultWeightKg());
            if (config.getPaperWidthMm() == null) {
                config.setPaperWidthMm(account.getPaperWidthMm()).setPaperHeightMm(account.getPaperHeightMm())
                        .setDpi(account.getDpi());
            }
        }
        return config;
    }

    @Override
    public TradeMerchantLogisticsConfigDO getRequiredOriginShippingConfig(TradeOrderSubDO origin, TradeLogisticsAccountDO account) {
        TradeMerchantLogisticsConfigDO config = getOriginConfig(origin, account);
        if (StrUtil.isBlank(config.getMonthlyCard())) throw exception(TRADE_MERCHANT_MONTHLY_CARD_NOT_CONFIGURED, origin.getMerchantId());
        return validateShipping(config);
    }

    @Override
    public TradeMerchantLogisticsConfigDO getRequiredOriginReturnConfig(TradeOrderSubDO origin, TradeLogisticsAccountDO account) {
        TradeMerchantLogisticsConfigDO config = getOriginConfig(origin, account);
        if (StrUtil.isBlank(config.getMonthlyCard())) throw exception(TRADE_MERCHANT_MONTHLY_CARD_NOT_CONFIGURED, origin.getMerchantId());
        return validateReturn(config);
    }

    private TradeMerchantLogisticsConfigDO validateShipping(TradeMerchantLogisticsConfigDO config) {
        requireProduct(config);
        requireWeight(config);
        if (!hasSender(config)) {
            throw exception(TRADE_MERCHANT_SF_CONFIG_INVALID, "请补全发件人、手机号和发件地址");
        }
        if (!SfLabelSpec.supports(config.getPaperWidthMm(), config.getPaperHeightMm(), config.getDpi())) {
            throw exception(TRADE_MERCHANT_SF_CONFIG_INVALID, "请选择面单纸张");
        }
        return config;
    }

    @Override
    public TradeMerchantLogisticsConfigDO getReturnAddressConfig(Long merchantId) {
        TradeMerchantLogisticsConfigDO config = configMapper.selectByMerchantId(merchantId);
        return config != null && hasReturnAddress(config) ? config : null;
    }

    @Override
    public TradeMerchantLogisticsConfigDO getRequiredReturnConfig(Long merchantId) {
        return validateReturn(requireBilledConfig(merchantId).setReturnServiceCode(SfProductCodes.STANDARD));
    }

    private static TradeMerchantLogisticsConfigDO validateReturn(TradeMerchantLogisticsConfigDO config) {
        if (!SfProductCodes.isReturnProduct(config.resolveReturnServiceCode())) {
            throw exception(TRADE_MERCHANT_SF_CONFIG_INVALID, "请选择有效的退货新单产品");
        }
        requireWeight(config);
        if (!hasReturnAddress(config)) {
            throw exception(TRADE_MERCHANT_SF_CONFIG_INVALID, "请补全退货收件人、手机号和地址");
        }
        return config;
    }

    private TradeMerchantLogisticsConfigDO requireBilledConfig(Long merchantId) {
        TradeMerchantLogisticsConfigDO config = merchantId == null ? null : configMapper.selectByMerchantId(merchantId);
        if (config == null || StrUtil.isBlank(config.getMonthlyCard())) {
            throw exception(TRADE_MERCHANT_MONTHLY_CARD_NOT_CONFIGURED, merchantId);
        }
        return config;
    }

    private static void requireProduct(TradeMerchantLogisticsConfigDO config) {
        if (!validProduct(config)) {
            throw exception(TRADE_MERCHANT_SF_CONFIG_INVALID, "请选择默认寄件产品");
        }
    }

    private static void requireWeight(TradeMerchantLogisticsConfigDO config) {
        if (!validWeight(config)) {
            throw exception(TRADE_MERCHANT_SF_CONFIG_INVALID, "请设置默认包裹重量");
        }
    }

    private static boolean validProduct(TradeMerchantLogisticsConfigDO config) {
        return SfProductCodes.isShippingProduct(config.getServiceCode());
    }

    private static boolean validStandardProduct(String serviceCode) {
        return "1".equals(serviceCode) || "2".equals(serviceCode);
    }

    private static boolean validWeight(TradeMerchantLogisticsConfigDO config) {
        return config.getDefaultWeightKg() != null && config.getDefaultWeightKg().signum() > 0;
    }

    private static boolean configured(TradeMerchantLogisticsConfigDO config) {
        return StrUtil.isNotBlank(config.getMonthlyCard()) && hasSender(config) && shippingSettingsConfigured(config);
    }

    private static boolean shippingSettingsConfigured(TradeMerchantLogisticsConfigDO config) {
        return validProduct(config) && validStandardProduct(config.resolveReturnServiceCode()) && validWeight(config)
                // 使用原单地址时，在退货时校验订单的发件快照，旧订单仍按原逻辑校验。
                && (!Boolean.FALSE.equals(config.getReturnSameAsSender()) || hasReturnAddress(config))
                && SfLabelSpec.supports(config.getPaperWidthMm(), config.getPaperHeightMm(), config.getDpi());
    }

    private static boolean hasSender(TradeMerchantLogisticsConfigDO config) {
        return StrUtil.isAllNotBlank(config.getSenderName(), config.getSenderPhone(), config.getSenderProvince(),
                config.getSenderCity(), config.getSenderAddress());
    }

    private static boolean updatesReturnAddress(MerchantSfLogisticsConfigSaveReqVO request) {
        return request.getReturnSameAsSender() != null || request.getReturnName() != null
                || request.getReturnPhone() != null || request.getReturnProvince() != null
                || request.getReturnCity() != null || request.getReturnDistrict() != null
                || request.getReturnAddress() != null;
    }

    private static boolean hasReturnAddress(TradeMerchantLogisticsConfigDO config) {
        if (!Boolean.FALSE.equals(config.getReturnSameAsSender())) {
            return hasSender(config);
        }
        return StrUtil.isAllNotBlank(config.getReturnName(), config.getReturnPhone(), config.getReturnProvince(),
                config.getReturnCity(), config.getReturnAddress());
    }

    private static String mask(String value) {
        if (StrUtil.isBlank(value)) return null;
        return value.length() <= 4 ? "****" : "****" + StrUtil.subSuf(value, value.length() - 4);
    }
}
