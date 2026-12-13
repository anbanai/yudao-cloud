package cn.iocoder.yudao.module.trade.service.logistics;

import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.module.trade.controller.merchant.logistics.vo.ShippingCardCreateReqVO;
import cn.iocoder.yudao.module.trade.controller.merchant.logistics.vo.ShippingCardUpdateReqVO;
import cn.iocoder.yudao.module.trade.dal.dataobject.logistics.*;
import cn.iocoder.yudao.module.trade.dal.mysql.delivery.DeliveryExpressTemplateMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.logistics.*;
import cn.iocoder.yudao.module.trade.framework.logistics.sf.SfOpenApiClient;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import cn.iocoder.yudao.module.trade.dal.dataobject.delivery.DeliveryExpressTemplateDO;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.mockito.ArgumentCaptor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class MerchantShippingCardServiceTest {
    private final MerchantShippingCardMapper mapper = mock(MerchantShippingCardMapper.class);
    private final SfOpenApiClient sf = mock(SfOpenApiClient.class);
    private final TradeLogisticsAccountMapper accounts = mock(TradeLogisticsAccountMapper.class);
    private final TradeLogisticsPrintDeviceMapper devices = mock(TradeLogisticsPrintDeviceMapper.class);
    private final TradeLogisticsAccountDO account = new TradeLogisticsAccountDO().setId(7L);
    private final MerchantShippingCardService service = new MerchantShippingCardService(mapper,
            mock(DeliveryExpressTemplateMapper.class), accounts, devices, sf);
    private final MerchantShippingCardDO card = new MerchantShippingCardDO().setId(2L).setMerchantId(3L)
            .setMonthlyCard("1234567890").setSenderName("发件人").setSenderPhone("13800138000")
            .setSenderProvince("四川").setSenderCity("乐山").setSenderDistrict("峨眉山").setSenderAddress("仓库")
            .setDefaultDeviceId(5L);

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(service, "channelCode", "channel");
        when(mapper.selectById(2L)).thenReturn(card);
        when(accounts.selectDefaultEnabled()).thenReturn(account);
    }

    private void mockAudit(TradeLogisticsAccountDO target, boolean authorized) {
        var request = JsonNodeFactory.instance.objectNode().put("channelCode", "channel")
                .put("userID", "3").put("customerNO", "1234567890");
        when(sf.invoke(target, "COM_RECE_PLATFORM_CUSTOMERNO_QUERY_AUDIT_RESP", request))
                .thenReturn(JsonNodeFactory.instance.objectNode().put("success", true).put("obj", authorized));
    }

    @Test
    void confirmationRequiresPositiveCarrierResultAndMasksCard() {
        mockAudit(account, true);
        var confirmed = service.confirm(3L, 2L);
        assertThat(confirmed.getStatus()).isEqualTo("VERIFIED");
        assertThat(confirmed.getMaskedMonthlyCard()).isEqualTo("****7890");
        when(sf.invoke(account, "COM_RECE_PLATFORM_CUSTOMERNO_QUERY_AUDIT_RESP", JsonNodeFactory.instance.objectNode()
                .put("channelCode", "channel").put("userID", "3").put("customerNO", "1234567890")))
                .thenReturn(JsonNodeFactory.instance.objectNode().put("success", true).put("obj", false));
        assertThat(service.confirm(3L, 2L).getStatus()).isEqualTo("PENDING");
        assertThat(card.getStatus()).isEqualTo("PENDING");
    }

    @Test
    void missingChannelCodeDoesNotBlockSelectingOrUsingCard() {
        ReflectionTestUtils.setField(service, "channelCode", "");
        var confirmation = service.confirm(3L, 2L);

        assertThat(confirmation.getStatus()).isEqualTo("PENDING");
        assertThat(confirmation.getVerificationMessage()).contains("顺丰授权核验暂不可用");

        assertThat(service.getForTemplateSelection(3L, 2L)).isSameAs(card);
        assertThat(service.requireForUse(3L, 2L)).isSameAs(card);

        verifyNoInteractions(sf);
    }

    @Test
    void listDoesNotShowObsoleteVerificationRequirement() {
        card.setStatus("PENDING").setVerificationMessage("尚未核验。核验通过后才能用于运费模板和打单。");
        when(mapper.selectByMerchantId(3L)).thenReturn(List.of(card));

        assertThat(service.list(3L)).singleElement()
                .satisfies(result -> assertThat(result.getVerificationMessage()).contains("可按需手动查询"));
        verify(mapper, never()).updateById(any(MerchantShippingCardDO.class));
    }

    @Test
    void verifiedCardCanBeSelectedAndUsed() {
        card.setStatus("VERIFIED").setVerificationMessage("顺丰已确认认证");

        assertThat(service.getForTemplateSelection(3L, 2L)).isSameAs(card);
        assertThat(service.requireForUse(3L, 2L)).isSameAs(card);
    }

    @Test
    void legacyTemplateCanUseTheMerchantUniquePendingCardWithoutTemplateBinding() {
        card.setStatus("PENDING");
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
    void creatingCardSavesItWithoutCallingCarrierAuthorizationApi() {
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

        assertThat(created.getStatus()).isEqualTo("PENDING");
        assertThat(created.getVerificationMessage()).contains("可按需手动查询");
        verify(sf, never()).invoke(any(), anyString(), any());
    }

    @Test
    void manualAuthorizationCheckRequiresOwnerAndUsesDefaultAccount() {
        assertThatThrownBy(() -> service.confirm(4L, 2L)).isInstanceOf(ServiceException.class);
        verifyNoInteractions(accounts, sf);
        mockAudit(account, true);

        assertThat(service.confirm(3L, 2L).getStatus()).isEqualTo("VERIFIED");

        verify(accounts).selectDefaultEnabled();
        verify(sf).invoke(eq(account), eq("COM_RECE_PLATFORM_CUSTOMERNO_QUERY_AUDIT_RESP"), any());
    }

    @Test
    void migratedCardNeedsAWorkstationBeforeUse() {
        card.setStatus("VERIFIED").setDefaultDeviceId(null);
        assertThatThrownBy(() -> service.requireForUse(3L, 2L)).hasMessageContaining("默认工作站");
    }

    @Test
    void editingSenderDoesNotWriteAuthorizationOrCardNumber() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), DeliveryExpressTemplateDO.class);
        card.setStatus("VERIFIED").setVerificationMessage("顺丰已确认认证");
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
        verifyNoInteractions(sf);
    }

    @Test
    void editingCardRejectsAnotherMerchantsWorkstation() {
        var request = new ShippingCardUpdateReqVO().setDefaultDeviceId(9L);
        assertThatThrownBy(() -> service.update(3L, 2L, request)).isInstanceOf(ServiceException.class);
        assertThat(card.getMonthlyCard()).isEqualTo("1234567890");
        verifyNoInteractions(sf);
    }
}
