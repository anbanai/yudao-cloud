package cn.iocoder.yudao.module.trade.service.logistics;

import cn.iocoder.yudao.module.product.api.merchant.ProductMerchantApi;
import cn.iocoder.yudao.module.trade.controller.merchant.logistics.vo.MerchantSfLogisticsConfigSaveReqVO;
import cn.iocoder.yudao.module.trade.dal.dataobject.logistics.MerchantShippingCardDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.logistics.TradeLogisticsAccountDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderSubDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.logistics.TradeMerchantLogisticsConfigDO;
import cn.iocoder.yudao.module.trade.dal.mysql.logistics.TradeLogisticsAccountMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.logistics.TradeMerchantLogisticsConfigMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TradeMerchantLogisticsConfigServiceImplTest {

    @Mock
    private TradeMerchantLogisticsConfigMapper configMapper;
    @Mock
    private TradeLogisticsAccountMapper accountMapper;
    @Mock
    private ProductMerchantApi productMerchantApi;
    @Mock
    private MerchantShippingCardService shippingCards;
    private final SfLabelTemplateResolver templates = new SfLabelTemplateResolver("", "");
    private TradeMerchantLogisticsConfigServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new TradeMerchantLogisticsConfigServiceImpl(configMapper, accountMapper, templates, productMerchantApi, shippingCards);
    }

    @Test
    void originFulfilmentUsesSnapshotsWithCarrierDefaultsForMerchantWithoutLegacyConfig() {
        var origin = new TradeOrderSubDO().setMerchantId(12L).setShippingCardId(4L).setMonthlyCard("SF-4")
                .setSenderName("四号仓").setSenderPhone("12345678").setSenderProvince("四川")
                .setSenderCity("成都").setSenderAddress("四号路");
        var account = new TradeLogisticsAccountDO().setServiceCode("2").setDefaultWeightKg(BigDecimal.ONE)
                .setPaperWidthMm(76).setPaperHeightMm(130).setDpi(203);
        when(shippingCards.get(12L, 4L)).thenReturn(new MerchantShippingCardDO().setServiceCode("247"));
        var shipping = service.getRequiredOriginShippingConfig(origin, account);
        assertThat(shipping.getMonthlyCard()).isEqualTo("SF-4");
        assertThat(shipping.getServiceCode()).isEqualTo("247");
        assertThat(shipping.getPaperWidthMm()).isEqualTo(76);
        var returns = service.getRequiredOriginReturnConfig(origin, account);
        assertThat(returns.getSenderAddress()).isEqualTo("四号路");
        assertThat(returns.resolveReturnServiceCode()).isEqualTo("2");
    }

    @Test
    void usesOnlyTheOriginCardsWeightPaperAndReturnAddress() {
        var origin = new TradeOrderSubDO().setMerchantId(12L).setShippingCardId(4L).setMonthlyCard("SF-4")
                .setSenderName("四号仓").setSenderPhone("12345678").setSenderProvince("四川")
                .setSenderCity("成都").setSenderAddress("原发件地址");
        when(shippingCards.get(12L, 4L)).thenReturn(new MerchantShippingCardDO()
                .setServiceCode("1").setReturnServiceCode("247").setMonthlyCard("not-the-snapshot").setSenderAddress("当前发件地址")
                .setDefaultWeightKg(new BigDecimal("2.100")).setPaperWidthMm(100).setPaperHeightMm(150).setDpi(203)
                .setReturnSameAsSender(false).setReturnName("退货仓").setReturnPhone("15912345678")
                .setReturnProvince("上海").setReturnCity("上海").setReturnAddress("五号路"));
        var shipping = service.getRequiredOriginShippingConfig(origin, null);
        assertThat(shipping.getDefaultWeightKg()).isEqualByComparingTo("2.100");
        assertThat(shipping.getPaperWidthMm()).isEqualTo(100);
        assertThat(shipping.getMonthlyCard()).isEqualTo("SF-4");
        assertThat(shipping.getSenderAddress()).isEqualTo("原发件地址");
        assertThat(shipping.getServiceCode()).isEqualTo("1");
        var returns = service.getRequiredOriginReturnConfig(origin, null);
        assertThat(returns.getReturnAddress()).isEqualTo("五号路");
        assertThat(returns.resolveReturnServiceCode()).isEqualTo("247");
        org.mockito.Mockito.verifyNoInteractions(configMapper);
    }

    @Test
    void manualReturnRequiresAnAddressButNoCarrierBillingAccount() {
        var config = new TradeMerchantLogisticsConfigDO().setSenderName("仓库").setSenderPhone("12345678")
                .setSenderProvince("四川省").setSenderCity("成都市").setSenderAddress("1号");
        when(configMapper.selectByMerchantId(12L)).thenReturn(config);
        assertThat(service.getReturnAddressConfig(12L)).isSameAs(config);
        config.setReturnSameAsSender(false);
        assertThat(service.getReturnAddressConfig(12L)).isNull();
    }

    @Test
    void loadsMerchantMonthlyCardWhenAnotherConfigMapperExists() {
        try (var context = new AnnotationConfigApplicationContext()) {
            context.registerBean("configMapper", Object.class);
            context.registerBean("tradeMerchantLogisticsConfigMapper", TradeMerchantLogisticsConfigMapper.class,
                    () -> configMapper);
            context.registerBean(TradeLogisticsAccountMapper.class, () -> accountMapper);
            context.registerBean(ProductMerchantApi.class, () -> productMerchantApi);
            context.registerBean(SfLabelTemplateResolver.class, () -> templates);
            context.register(TradeMerchantLogisticsConfigServiceImpl.class);
            context.registerBean(MerchantShippingCardService.class, () -> shippingCards);
            context.refresh();

            when(configMapper.selectByMerchantId(12L)).thenReturn(new TradeMerchantLogisticsConfigDO()
                    .setMerchantId(12L).setMonthlyCard("SF123456789"));
            assertThat(context.getBean(TradeMerchantLogisticsConfigService.class).get(12L).getMonthlyCardMasked())
                    .isEqualTo("****6789");
        }
    }

    @Test
    void listsOnlyAvailableOptedInMerchants() {
        when(configMapper.selectDelegateMerchantIds()).thenReturn(List.of(), List.of(12L, 13L));
        assertThat(service.getDelegateMerchants()).isEmpty();
        when(productMerchantApi.getAvailableNames(List.of(12L, 13L))).thenReturn(success(Map.of(13L, "新店")));
        assertThat(service.getDelegateMerchants()).containsExactlyEntriesOf(Map.of(13L, "新店"));
    }

    @Test
    void storeCanEnableAndRevokeDelegationAndAvailabilityIsCheckedAtCreation() {
        var config = new TradeMerchantLogisticsConfigDO().setId(3L).setMerchantId(12L).setMonthlyCard("card")
                .setServiceCode("2").setDefaultWeightKg(BigDecimal.ONE).setPaperWidthMm(76).setPaperHeightMm(130)
                .setDpi(203).setSenderName("仓库").setSenderPhone("123").setSenderProvince("四川")
                .setSenderCity("成都").setSenderAddress("一号");
        when(configMapper.selectByMerchantIdForUpdate(12L)).thenReturn(config);
        service.saveForMerchant(12L, new MerchantSfLogisticsConfigSaveReqVO().setDelegateEnabled(true));
        service.saveForMerchant(12L, new MerchantSfLogisticsConfigSaveReqVO().setSenderName("新仓库"));
        when(productMerchantApi.validateMerchantAvailable(12L)).thenReturn(success(true), success(false));
        assertThat(service.getRequiredDelegateShippingConfig(12L)).isSameAs(config);
        assertThatThrownBy(() -> service.getRequiredDelegateShippingConfig(12L)).hasMessageContaining("不可经营");
        service.saveForMerchant(12L, new MerchantSfLogisticsConfigSaveReqVO().setDelegateEnabled(false));
        assertThatThrownBy(() -> service.getRequiredDelegateShippingConfig(12L)).hasMessageContaining("已关闭");
    }

    @Test
    void getForMerchantReturnsOnlyMaskedCard() {
        when(configMapper.selectByMerchantId(12L)).thenReturn(new TradeMerchantLogisticsConfigDO()
                .setId(3L).setMerchantId(12L).setMonthlyCard("SF123456789"));

        var result = service.getForMerchant(12L);

        assertThat(result.getMonthlyCardMasked()).isEqualTo("****6789");
    }

    @Test
    void saveUpdatesTheExistingMerchantConfiguration() {
        TradeMerchantLogisticsConfigDO config = new TradeMerchantLogisticsConfigDO()
                .setId(3L).setMerchantId(12L).setMonthlyCard("OLD-CARD");
        when(configMapper.selectByMerchantIdForUpdate(12L)).thenReturn(config);

        service.saveForMerchant(12L, new MerchantSfLogisticsConfigSaveReqVO()
                .setMonthlyCard(" ").setServiceCode("2").setSenderName("本店"));

        assertThat(config.getMonthlyCard()).isEqualTo("OLD-CARD");
        assertThat(config.getSenderName()).isEqualTo("本店");
        assertThat(config.getServiceCode()).isEqualTo("2");
        verify(configMapper).updateById(config);
    }

    @Test
    void merchantSaveUsesAuthenticatedMerchantId() {
        when(configMapper.selectByMerchantIdForUpdate(12L)).thenReturn(null);

        service.saveForMerchant(12L, new MerchantSfLogisticsConfigSaveReqVO().setMonthlyCard("MERCHANT-CARD"));

        var config = org.mockito.ArgumentCaptor.forClass(TradeMerchantLogisticsConfigDO.class);
        verify(configMapper).insert(config.capture());
        assertThat(config.getValue().getMerchantId()).isEqualTo(12L);
        assertThat(config.getValue().getMonthlyCard()).isEqualTo("MERCHANT-CARD");
    }

    @Test
    void merchantCanSaveShippingDefaultsWithoutManagingMonthlyCardHere() {
        when(configMapper.selectByMerchantIdForUpdate(12L)).thenReturn(null);

        service.saveForMerchant(12L, new MerchantSfLogisticsConfigSaveReqVO().setServiceCode("2")
                .setDefaultWeightKg(BigDecimal.ONE));

        var config = org.mockito.ArgumentCaptor.forClass(TradeMerchantLogisticsConfigDO.class);
        verify(configMapper).insert(config.capture());
        assertThat(config.getValue().getMonthlyCard()).isEmpty();
        assertThat(config.getValue().getServiceCode()).isEqualTo("2");
    }

    @Test
    void cardBasedSettingsReadinessDoesNotDependOnGlobalSenderOrMonthlyCard() {
        when(configMapper.selectByMerchantId(12L)).thenReturn(new TradeMerchantLogisticsConfigDO()
                .setServiceCode("2").setDefaultWeightKg(BigDecimal.ONE)
                .setReturnSameAsSender(true).setPaperWidthMm(76).setPaperHeightMm(130).setDpi(203));

        var result = service.getForMerchant(12L);

        assertThat(result.isShippingSettingsConfigured()).isTrue();
        assertThat(result.isConfigured()).isFalse();
    }

    @Test
    void savingDefaultsDoesNotValidateOrReplaceExistingDelegationDetails() {
        var config = new TradeMerchantLogisticsConfigDO().setId(3L).setMerchantId(12L)
                .setDelegateEnabled(true).setSenderName("旧代发仓");
        when(configMapper.selectByMerchantIdForUpdate(12L)).thenReturn(config);

        service.saveForMerchant(12L, new MerchantSfLogisticsConfigSaveReqVO()
                .setServiceCode("247").setReturnServiceCode("2").setReturnSameAsSender(true));

        verify(configMapper).updateById(config);
        assertThat(config.getDelegateEnabled()).isTrue();
        assertThat(config.getSenderName()).isEqualTo("旧代发仓");
        assertThat(config.getServiceCode()).isEqualTo("247");
    }

    @Test
    void revokingDelegationDoesNotRequireCompletingAnExistingReturnAddress() {
        var config = new TradeMerchantLogisticsConfigDO().setId(3L).setMerchantId(12L)
                .setDelegateEnabled(true).setReturnSameAsSender(false);
        when(configMapper.selectByMerchantIdForUpdate(12L)).thenReturn(config);

        service.saveForMerchant(12L, new MerchantSfLogisticsConfigSaveReqVO().setDelegateEnabled(false));

        verify(configMapper).updateById(config);
        assertThat(config.getDelegateEnabled()).isFalse();
        assertThatThrownBy(() -> service.saveForMerchant(12L,
                new MerchantSfLogisticsConfigSaveReqVO().setReturnSameAsSender(false)))
                .hasMessageContaining("独立退货地址");
    }

    @Test
    void enablingDelegationRequiresItsOwnMonthlyCard() {
        when(configMapper.selectByMerchantIdForUpdate(12L)).thenReturn(null);

        assertThatThrownBy(() -> service.saveForMerchant(12L,
                new MerchantSfLogisticsConfigSaveReqVO().setDelegateEnabled(true)))
                .hasMessageContaining("月结卡");
    }

    @Test
    void merchantGetsAvailablePaperAndAdminGetsCompletionAndMaskedCard() {
        var config = new TradeMerchantLogisticsConfigDO().setMerchantId(12L).setMonthlyCard("SF123456")
                .setServiceCode("1").setDefaultWeightKg(BigDecimal.ONE)
                .setSenderName("仓库").setSenderPhone("13800138000").setSenderProvince("四川")
                .setSenderCity("成都").setSenderAddress("一号").setPaperWidthMm(76).setPaperHeightMm(130).setDpi(203);
        when(configMapper.selectByMerchantId(12L)).thenReturn(config);
        when(accountMapper.selectDefaultEnabled()).thenReturn(new TradeLogisticsAccountDO().setPartnerId("partner"));

        var merchant = service.getForMerchant(12L);
        assertThat(merchant.getSupportedPaperSpecs()).containsExactly("76x130");
        assertThat(merchant.getReturnSameAsSender()).isTrue();
        assertThat(merchant.getSenderName()).isEqualTo("仓库");
        assertThat(service.get(12L).isConfigured()).isTrue();
        assertThat(service.get(12L).getMonthlyCardMasked()).isEqualTo("****3456");
    }

    @Test
    void returnCanUseIndependentWarehouseWithoutOutboundLabelOrSender() {
        var config = new TradeMerchantLogisticsConfigDO().setMerchantId(12L).setMonthlyCard("card")
                .setServiceCode("2").setDefaultWeightKg(BigDecimal.ONE).setReturnSameAsSender(false)
                .setReturnName("售后").setReturnPhone("13800138000").setReturnProvince("四川")
                .setReturnCity("成都").setReturnAddress("二号");
        when(configMapper.selectByMerchantId(12L)).thenReturn(config);
        assertThat(service.getRequiredReturnConfig(12L)).isSameAs(config);
        assertThatThrownBy(() -> service.getRequiredShippingConfig(12L)).hasMessageContaining("发件");
        config.setReturnSameAsSender(true);
        assertThatThrownBy(() -> service.getRequiredReturnConfig(12L)).hasMessageContaining("退货收件人");
    }

    @Test
    void cannotChooseAnotherAccountsLegacyLargeTemplate() {
        var account = new TradeLogisticsAccountDO().setPartnerId("partner").setPaperWidthMm(100)
                .setPaperHeightMm(150).setTemplateCode("fm_old_large");
        assertThat(templates.requireTemplate(account, 100, 150, 203)).isEqualTo("fm_old_large");
        var another = new TradeLogisticsAccountDO().setPartnerId("other");
        assertThatThrownBy(() -> templates.requireTemplate(another, 100, 150, 203)).hasMessageContaining("规格");
        assertThat(templates.requireTemplate(another, 76, 130, 203)).isEqualTo("fm_76130_standard_other");
        assertThat(new SfLabelTemplateResolver("fm_server", "").supportedPaperSpecs(another))
                .containsExactly("76x130", "100x150");
    }

    @Test
    void configured76x130TemplateOverridesPartnerDefault() {
        var account = new TradeLogisticsAccountDO().setPartnerId("partner");
        var resolver = new SfLabelTemplateResolver("", "fm_76130_standard_custom_10063549149_1");

        assertThat(resolver.requireTemplate(account, 76, 130, 203))
                .isEqualTo("fm_76130_standard_custom_10063549149_1");
        assertThat(resolver.supportedPaperSpecs(account)).contains("76x130");
    }
}
