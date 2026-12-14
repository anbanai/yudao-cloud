package cn.iocoder.yudao.module.trade.service.logistics;

import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.framework.common.util.json.JsonUtils;
import cn.iocoder.yudao.module.trade.controller.merchant.logistics.vo.ShippingCardCreateReqVO;
import cn.iocoder.yudao.module.trade.controller.merchant.logistics.vo.ShippingCardUpdateReqVO;
import cn.iocoder.yudao.module.trade.dal.dataobject.delivery.DeliveryExpressTemplateDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.logistics.MerchantShippingCardDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.logistics.TradeLogisticsPrintDeviceDO;
import cn.iocoder.yudao.module.trade.dal.mysql.delivery.DeliveryExpressTemplateMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.logistics.MerchantShippingCardMapper;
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

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class MerchantShippingCardServiceTest {
    private final MerchantShippingCardMapper mapper = mock(MerchantShippingCardMapper.class);
    private final DeliveryExpressTemplateMapper templates = mock(DeliveryExpressTemplateMapper.class);
    private final TradeLogisticsPrintDeviceMapper devices = mock(TradeLogisticsPrintDeviceMapper.class);
    private final MerchantShippingCardService service = new MerchantShippingCardService(mapper, templates, devices);
    private final MerchantShippingCardDO card = new MerchantShippingCardDO().setId(2L).setMerchantId(3L)
            .setMonthlyCard("1234567890").setSenderName("发件人").setSenderPhone("13800138000")
            .setSenderProvince("四川").setSenderCity("乐山").setSenderDistrict("峨眉山").setSenderAddress("仓库")
            .setDefaultDeviceId(5L);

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
        request.setMonthlyCard("1234567890");
        request.setDefaultDeviceId(5L);
        request.setSenderName("发件人");
        request.setSenderPhone("13800138000");
        request.setSenderProvince("四川");
        request.setSenderCity("乐山");
        request.setSenderDistrict("峨眉山");
        request.setSenderAddress("仓库");

        var created = service.create(3L, request);

        assertThat(created.isShippingDetailsComplete()).isTrue();
        assertThat(JsonUtils.toJsonString(created))
                .doesNotContain("status", "verificationMessage", "monthlyCard");
        verify(mapper).insert(argThat((MerchantShippingCardDO saved) -> saved.getStatus() == null && saved.getVerificationMessage() == null));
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
        service.update(3L, 2L, new ShippingCardUpdateReqVO().setDefaultDeviceId(5L).setSenderCity("成都"));

        var update = ArgumentCaptor.forClass(MerchantShippingCardDO.class);
        verify(mapper).updateById(update.capture());
        assertThat(update.getValue().getId()).isEqualTo(2L);
        assertThat(update.getValue().getSenderCity()).isEqualTo("成都");
        assertThat(update.getValue().getStatus()).isNull();
        assertThat(update.getValue().getVerificationMessage()).isNull();
        assertThat(update.getValue().getMonthlyCard()).isNull();
        verify(templates).update(isNull(), argThat(wrapper ->
                wrapper.getSqlSet().contains("sender_city")
                        && wrapper.getCustomSqlSegment().contains("merchant_id")
                        && wrapper.getCustomSqlSegment().contains("billing_card_id")));
    }

    @Test
    void editingCardRejectsAnotherMerchantsWorkstation() {
        var request = new ShippingCardUpdateReqVO().setDefaultDeviceId(9L);
        assertThatThrownBy(() -> service.update(3L, 2L, request)).isInstanceOf(ServiceException.class);
        assertThat(card.getMonthlyCard()).isEqualTo("1234567890");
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
            "senderDistrict", "senderAddress", "defaultDeviceId"})
    void incompleteShippingDetailsStillBlockSelectionAndUse(String field) {
        org.springframework.test.util.ReflectionTestUtils.setField(card, field, null);
        when(mapper.selectByMerchantId(3L)).thenReturn(List.of(card));

        assertThat(service.list(3L)).singleElement()
                .satisfies(result -> assertThat(result.isShippingDetailsComplete()).isFalse());
        assertThatThrownBy(() -> service.getForTemplateSelection(3L, 2L))
                .isInstanceOf(ServiceException.class).hasMessageContaining("寄件资料和默认工作站");
        assertThatThrownBy(() -> service.requireForUse(3L, 2L))
                .isInstanceOf(ServiceException.class).hasMessageContaining("寄件资料和默认工作站");
        assertThatThrownBy(() -> service.requireForUse(3L, null))
                .isInstanceOf(ServiceException.class).hasMessageContaining("寄件资料和默认工作站");
    }

    @Test
    void duplicateCardStillReturnsConfigurationError() {
        when(devices.selectByIdAndMerchantScope(5L, 3L))
                .thenReturn(new TradeLogisticsPrintDeviceDO().setStatus(0));
        doThrow(new DuplicateKeyException("duplicate")).when(mapper).insert(any(MerchantShippingCardDO.class));
        var request = new ShippingCardCreateReqVO();
        request.setDefaultDeviceId(5L);

        assertThatThrownBy(() -> service.create(3L, request))
                .isInstanceOf(ServiceException.class).hasMessageContaining("此月结卡已登记");
    }

    @Test
    void disabledOrPendingWorkstationStillCannotBeUsed() {
        var request = new ShippingCardCreateReqVO();
        request.setDefaultDeviceId(5L);
        when(devices.selectByIdAndMerchantScope(5L, 3L))
                .thenReturn(new TradeLogisticsPrintDeviceDO().setStatus(1));
        assertThatThrownBy(() -> service.create(3L, request))
                .isInstanceOf(ServiceException.class).hasMessageContaining("可用的打印工作站");
        when(devices.selectByIdAndMerchantScope(5L, 3L))
                .thenReturn(new TradeLogisticsPrintDeviceDO().setStatus(0).setEnrollmentKey("pending"));
        assertThatThrownBy(() -> service.create(3L, request))
                .isInstanceOf(ServiceException.class).hasMessageContaining("可用的打印工作站");
        verify(mapper, never()).insert(any(MerchantShippingCardDO.class));
    }
}
