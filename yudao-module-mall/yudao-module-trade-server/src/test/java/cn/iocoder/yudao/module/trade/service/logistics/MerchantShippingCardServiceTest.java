package cn.iocoder.yudao.module.trade.service.logistics;

import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.framework.common.util.json.JsonUtils;
import cn.iocoder.yudao.module.trade.controller.merchant.logistics.vo.ShippingCardCreateReqVO;
import cn.iocoder.yudao.module.trade.controller.merchant.logistics.vo.ShippingCardDefaultsSaveReqVO;
import cn.iocoder.yudao.module.trade.controller.merchant.logistics.vo.ShippingCardReturnSaveReqVO;
import cn.iocoder.yudao.module.trade.controller.merchant.logistics.vo.ShippingCardUpdateReqVO;
import cn.iocoder.yudao.module.trade.dal.dataobject.delivery.DeliveryExpressTemplateDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.logistics.MerchantShippingCardDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.logistics.TradeLogisticsPrintDeviceDO;
import cn.iocoder.yudao.module.trade.dal.mysql.delivery.DeliveryExpressTemplateMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.logistics.MerchantShippingCardMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.logistics.TradeLogisticsAccountMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.logistics.TradeLogisticsPrintDeviceMapper;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DuplicateKeyException;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class MerchantShippingCardServiceTest {
    private final MerchantShippingCardMapper mapper = mock(MerchantShippingCardMapper.class);
    private final DeliveryExpressTemplateMapper templates = mock(DeliveryExpressTemplateMapper.class);
    private final TradeLogisticsPrintDeviceMapper devices = mock(TradeLogisticsPrintDeviceMapper.class);
    private final TradeLogisticsAccountMapper accounts = mock(TradeLogisticsAccountMapper.class);
    private final MerchantShippingCardService service = new MerchantShippingCardService(mapper, templates, accounts, new SfLabelTemplateResolver("", ""));
    private final MerchantShippingCardDO card = new MerchantShippingCardDO().setId(2L).setMerchantId(3L)
            .setMonthlyCard("1234567890").setSenderName("发件人").setSenderPhone("13800138000")
            .setSenderProvince("四川").setSenderCity("乐山").setSenderDistrict("峨眉山").setSenderAddress("仓库");

    @BeforeEach
    void setUp() {
        when(mapper.selectById(2L)).thenReturn(card);
    }

    @Test
    void listReturnsShippingDetailsWithoutAuthorizationState() {
        card.setStatus("VERIFIED").setVerificationMessage("顺丰已确认认证");
        when(mapper.selectByMerchantId(3L)).thenReturn(List.of(card));

        assertThat(service.list(3L)).singleElement().satisfies(result -> {
            assertThat(result.isShippingDetailsComplete()).isTrue();
            assertThat(result.getMaskedMonthlyCard()).isEqualTo("****7890");
            assertThat(JsonUtils.toJsonString(result))
                    .doesNotContain("status", "verificationMessage", "monthlyCard");
        });
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"PENDING", "VERIFIED"})
    void legacyAuthorizationStateDoesNotBlockSelectingOrUsingCard(String status) {
        card.setStatus(status);

        assertThat(service.getForTemplateSelection(3L, 2L)).isSameAs(card);
        assertThat(service.requireForUse(3L, 2L)).isSameAs(card);
    }

    @Test
    void creatingCardDoesNotInitializeAuthorizationState() {
        when(devices.selectByIdAndMerchantScope(5L, 3L))
                .thenReturn(new TradeLogisticsPrintDeviceDO().setStatus(0));
        var request = new ShippingCardCreateReqVO();
        request.setName("峨眉仓");
        request.setServiceCode("247");
        request.setMonthlyCard("1234567890");
        request.setSenderName("发件人");
        request.setSenderPhone("13800138000");
        request.setSenderProvince("四川");
        request.setSenderCity("乐山");
        request.setSenderDistrict("峨眉山");
        request.setSenderAddress("仓库");

        var created = service.create(3L, request);

        assertThat(created.isShippingDetailsComplete()).isTrue();
        assertThat(created.getReturnServiceCode()).isEqualTo("2");
        assertThat(JsonUtils.toJsonString(created))
                .doesNotContain("status", "verificationMessage", "monthlyCard");
        verify(mapper).insert(argThat((MerchantShippingCardDO saved) -> saved.getStatus() == null && saved.getVerificationMessage() == null));
    }

    @Test
    void createPersistsSenderDefaultsAndReturnsTogether() {
        var request = new ShippingCardCreateReqVO();
        request.setServiceCode("247");
        request.setMonthlyCard("1234567890");
        request.setSenderName("寄件仓");
        request.setDefaults(new ShippingCardDefaultsSaveReqVO(new BigDecimal("1.25"), null, null, null));
        request.setReturns(new ShippingCardReturnSaveReqVO(false, " 售后仓 ", "13800138000",
                "四川", "乐山", "峨眉山", "仓库", "247"));

        var saved = service.create(3L, request);

        verify(mapper).insert(argThat((MerchantShippingCardDO inserted) ->
                "247".equals(inserted.getServiceCode()) && "寄件仓".equals(inserted.getSenderName()) && "售后仓".equals(inserted.getReturnName())
                        && new BigDecimal("1.25").equals(inserted.getDefaultWeightKg())));
        assertThat(saved.getReturnSameAsSender()).isFalse();
        assertThat(saved.getReturnName()).isEqualTo("售后仓");
        assertThat(saved.getReturnServiceCode()).isEqualTo("247");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "999"})
    void rejectsMissingOrUnsupportedShippingProduct(String serviceCode) {
        var create = new ShippingCardCreateReqVO();
        create.setServiceCode(serviceCode);
        assertThatThrownBy(() -> service.create(3L, create))
                .isInstanceOf(ServiceException.class).hasMessageContaining("发货产品");
        assertThatThrownBy(() -> service.update(3L, 2L, new ShippingCardUpdateReqVO().setServiceCode(serviceCode)))
                .isInstanceOf(ServiceException.class).hasMessageContaining("发货产品");
        verify(mapper, never()).insert(any(MerchantShippingCardDO.class));
        verify(mapper, never()).updateById(any(MerchantShippingCardDO.class));
    }

    @ParameterizedTest
    @ValueSource(strings = {"1", "", "999"})
    void rejectsUnsupportedReturnProductsBeforeWriting(String code) {
        var returns = new ShippingCardReturnSaveReqVO(true, null, null, null, null, null, null, code);
        var create = new ShippingCardCreateReqVO();
        create.setServiceCode("2").setReturns(returns);
        assertThatThrownBy(() -> service.create(3L, create))
                .isInstanceOf(ServiceException.class).hasMessageContaining("退货新单产品");
        assertThatThrownBy(() -> service.update(3L, 2L, create))
                .isInstanceOf(ServiceException.class).hasMessageContaining("退货新单产品");
        verify(mapper, never()).insert(any(MerchantShippingCardDO.class));
        verify(mapper, never()).updateById(any(MerchantShippingCardDO.class));
        verify(mapper, never()).update(any(), any());
    }

    @Test
    void legacyReturnAddressChangePreservesTheSelectedProduct() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), MerchantShippingCardDO.class);
        card.setReturnServiceCode("247");
        service.saveReturns(3L, 2L, new ShippingCardReturnSaveReqVO(true, null, null, null, null, null, null, null));
        assertThat(card.getReturnServiceCode()).isEqualTo("247");
        verify(mapper).update(isNull(), argThat(wrapper -> !wrapper.getSqlSet().contains("return_service_code")));
    }

    @Test
    void updateRejectsInvalidReturnBeforeWritingCardOrTemplate() {
        var request = new ShippingCardUpdateReqVO().setServiceCode("2").setSenderCity("成都")
                .setReturns(new ShippingCardReturnSaveReqVO(false, null, null, null, null, null, null, "2"));

        assertThatThrownBy(() -> service.update(3L, 2L, request))
                .isInstanceOf(ServiceException.class).hasMessageContaining("售后仓");
        verifyNoInteractions(templates);
        verify(mapper, never()).updateById(any(MerchantShippingCardDO.class));
        verify(mapper, never()).update(any(), any());
    }

    @Test
    void updatingCardCanSetNewDefaultsAndClearPreviousWarehouse() {
        var assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, DeliveryExpressTemplateDO.class);
        TableInfoHelper.initTableInfo(assistant, MerchantShippingCardDO.class);
        card.setReturnSameAsSender(false).setReturnName("售后仓");
        var request = new ShippingCardUpdateReqVO().setServiceCode("2").setSenderCity("成都")
                .setDefaults(new ShippingCardDefaultsSaveReqVO(new BigDecimal("2.25"), null, null, null))
                .setReturns(new ShippingCardReturnSaveReqVO(true, null, null, null, null, null, null, "247"));

        var updated = service.update(3L, 2L, request);

        verify(mapper).updateById(argThat((MerchantShippingCardDO update) ->
                "成都".equals(update.getSenderCity()) && new BigDecimal("2.25").equals(update.getDefaultWeightKg())));
        verify(mapper).update(isNull(), argThat(wrapper -> wrapper.getSqlSet().contains("return_name")
                && wrapper.getSqlSet().contains("return_service_code")
                && wrapper.getCustomSqlSegment().contains("merchant_id")));
        assertThat(updated.getReturnServiceCode()).isEqualTo("247");
        assertThat(updated.getReturnSameAsSender()).isTrue();
        assertThat(updated.getReturnName()).isNull();
        assertThat(updated.getDefaultWeightKg()).isEqualByComparingTo("2.25");
    }

    @Test
    void migratedCardCanUseTheMerchantUniqueCardWithoutTemplateBinding() {
        when(mapper.selectByMerchantId(3L)).thenReturn(List.of(card));

        assertThat(service.requireForUse(3L, null)).isSameAs(card);
    }

    @Test
    void legacyTemplateDoesNotGuessWhenMerchantHasMultipleCards() {
        when(mapper.selectByMerchantId(3L))
                .thenReturn(List.of(card, new MerchantShippingCardDO().setId(8L).setMerchantId(3L)));

        assertThatThrownBy(() -> service.requireForUse(3L, null))
                .isInstanceOf(ServiceException.class).hasMessageContaining("请在模板中选择发货卡");
    }

    @Test
    void editingSenderDoesNotWriteAuthorizationOrCardNumber() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""),
                DeliveryExpressTemplateDO.class);
        when(devices.selectByIdAndMerchantScope(5L, 3L))
                .thenReturn(new TradeLogisticsPrintDeviceDO().setStatus(0));
        service.update(3L, 2L, new ShippingCardUpdateReqVO().setServiceCode("2").setSenderCity("成都"));

        var update = ArgumentCaptor.forClass(MerchantShippingCardDO.class);
        verify(mapper).updateById(update.capture());
        assertThat(update.getValue().getId()).isEqualTo(2L);
        assertThat(update.getValue().getSenderCity()).isEqualTo("成都");
        assertThat(update.getValue().getServiceCode()).isEqualTo("2");
        assertThat(update.getValue().getStatus()).isNull();
        assertThat(update.getValue().getVerificationMessage()).isNull();
        assertThat(update.getValue().getMonthlyCard()).isNull();
        verify(templates).update(isNull(), argThat(wrapper ->
                wrapper.getSqlSet().contains("sender_city")
                        && wrapper.getCustomSqlSegment().contains("merchant_id")
                        && wrapper.getCustomSqlSegment().contains("billing_card_id")));
    }

    @Test
    void cardWithNoWorkstationCanBeUsed() {
        assertThat(service.requireForUse(3L, 2L)).isSameAs(card);
    }

    @Test
    void cardCannotBeSelectedOrUsedByAnotherMerchant() {
        assertThatThrownBy(() -> service.getForTemplateSelection(4L, 2L))
                .isInstanceOf(ServiceException.class);
        assertThatThrownBy(() -> service.requireForUse(4L, 2L))
                .isInstanceOf(ServiceException.class);
        verifyNoInteractions(devices, templates);
    }

    @Test
    void missingCardOrMerchantCannotBeUsed() {
        assertThatThrownBy(() -> service.requireForUse(null, 2L))
                .isInstanceOf(ServiceException.class).hasMessageContaining("所属商家");
        assertThatThrownBy(() -> service.requireForUse(3L, null))
                .isInstanceOf(ServiceException.class).hasMessageContaining("未登记");
        assertThatThrownBy(() -> service.requireForUse(3L, 99L))
                .isInstanceOf(ServiceException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"monthlyCard", "senderName", "senderPhone", "senderProvince", "senderCity",
            "senderDistrict", "senderAddress"})
    void incompleteShippingDetailsStillBlockSelectionAndUse(String field) {
        org.springframework.test.util.ReflectionTestUtils.setField(card, field, null);
        when(mapper.selectByMerchantId(3L)).thenReturn(List.of(card));

        assertThat(service.list(3L)).singleElement()
                .satisfies(result -> assertThat(result.isShippingDetailsComplete()).isFalse());
        assertThatThrownBy(() -> service.getForTemplateSelection(3L, 2L))
                .isInstanceOf(ServiceException.class).hasMessageContaining("寄件资料");
        assertThatThrownBy(() -> service.requireForUse(3L, 2L))
                .isInstanceOf(ServiceException.class).hasMessageContaining("寄件资料");
        assertThatThrownBy(() -> service.requireForUse(3L, null))
                .isInstanceOf(ServiceException.class).hasMessageContaining("寄件资料");
    }

    @Test
    void duplicateKeyIsNotReportedAsAlreadyRegistered() {
        when(devices.selectByIdAndMerchantScope(5L, 3L))
                .thenReturn(new TradeLogisticsPrintDeviceDO().setStatus(0));
        doThrow(new DuplicateKeyException("duplicate")).when(mapper).insert(any(MerchantShippingCardDO.class));
        var request = new ShippingCardCreateReqVO();
        request.setServiceCode("247");

        assertThatThrownBy(() -> service.create(3L, request))
                .isInstanceOf(DuplicateKeyException.class)
                .hasMessage("duplicate");
    }

}
