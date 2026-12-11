package cn.iocoder.yudao.module.trade.service.logistics;

import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.module.trade.controller.merchant.logistics.vo.ShippingCardUpdateReqVO;
import cn.iocoder.yudao.module.trade.dal.dataobject.logistics.*;
import cn.iocoder.yudao.module.trade.dal.mysql.delivery.DeliveryExpressTemplateMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.logistics.*;
import cn.iocoder.yudao.module.trade.framework.logistics.sf.SfOpenApiClient;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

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
        mockAudit(account, false);
        assertThatThrownBy(() -> service.confirmForSelection(3L, 2L)).isInstanceOf(ServiceException.class);
        assertThat(card.getStatus()).isEqualTo("PENDING");
    }

    @Test
    void requiresOwnerBeforeCallingCarrierAndUsesWaybillAccountForDispatch() {
        assertThatThrownBy(() -> service.confirm(4L, 2L)).isInstanceOf(ServiceException.class);
        verifyNoInteractions(accounts, sf);
        var actualAccount = new TradeLogisticsAccountDO().setId(8L);
        mockAudit(actualAccount, true);
        service.requireAuthorization(3L, 2L, actualAccount);
        verifyNoInteractions(accounts);
    }

    @Test
    void migratedCardNeedsAWorkstationBeforeUse() {
        card.setDefaultDeviceId(null);
        mockAudit(account, true);
        assertThat(service.confirm(3L, 2L).getStatus()).isEqualTo("PENDING");
    }

    @Test
    void editingCardRejectsAnotherMerchantsWorkstation() {
        var request = new ShippingCardUpdateReqVO().setDefaultDeviceId(9L);
        assertThatThrownBy(() -> service.update(3L, 2L, request)).isInstanceOf(ServiceException.class);
        assertThat(card.getMonthlyCard()).isEqualTo("1234567890");
        verifyNoInteractions(sf);
    }
}
