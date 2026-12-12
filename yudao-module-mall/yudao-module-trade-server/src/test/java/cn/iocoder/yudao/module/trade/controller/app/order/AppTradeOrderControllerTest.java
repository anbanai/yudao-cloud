package cn.iocoder.yudao.module.trade.controller.app.order;

import cn.iocoder.yudao.module.trade.controller.app.order.vo.AppTradeOrderSubRespVO;
import cn.iocoder.yudao.module.trade.dal.dataobject.delivery.DeliveryExpressDO;
import cn.iocoder.yudao.module.trade.service.delivery.DeliveryExpressService;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class AppTradeOrderControllerTest {

    @Test
    void testFillParcelCarriers_mixedAndUnknownCarriers() {
        var service = mock(DeliveryExpressService.class);
        var controller = new AppTradeOrderController();
        ReflectionTestUtils.setField(controller, "deliveryExpressService", service);
        when(service.getDeliveryExpress(2L)).thenReturn(new DeliveryExpressDO().setId(2L).setName("中通"));
        var parcels = List.of(new AppTradeOrderSubRespVO().setLogisticsId(1L),
                new AppTradeOrderSubRespVO().setLogisticsId(2L), new AppTradeOrderSubRespVO().setLogisticsId(2L),
                new AppTradeOrderSubRespVO().setLogisticsId(3L), new AppTradeOrderSubRespVO());

        controller.fillParcelCarriers(parcels, new DeliveryExpressDO().setId(1L).setName("顺丰"));

        assertThat(parcels).extracting(AppTradeOrderSubRespVO::getLogisticsName)
                .containsExactly("顺丰", "中通", "中通", null, null);
        verify(service).getDeliveryExpress(2L);
        verify(service).getDeliveryExpress(3L);
        verifyNoMoreInteractions(service);
    }
}
