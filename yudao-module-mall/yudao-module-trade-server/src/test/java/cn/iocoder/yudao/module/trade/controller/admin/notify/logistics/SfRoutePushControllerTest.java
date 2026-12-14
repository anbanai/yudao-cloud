package cn.iocoder.yudao.module.trade.controller.admin.notify.logistics;

import cn.iocoder.yudao.module.trade.controller.notify.logistics.vo.SfRoutePushReqVO;
import cn.iocoder.yudao.module.trade.service.logistics.SfRoutePushService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class SfRoutePushControllerTest {

    private SfRoutePushService service;
    private SfRoutePushController controller;

    @BeforeEach
    void setUp() {
        service = mock(SfRoutePushService.class);
        controller = new SfRoutePushController();
        ReflectionTestUtils.setField(controller, "service", service);
        ReflectionTestUtils.setField(controller, "objectMapper", new ObjectMapper());
        ReflectionTestUtils.setField(controller, "callbackToken", "0123456789abcdef");
    }

    @Test
    void routePushAcceptsOfficialFormXmlAndReturnsXmlAcknowledgement() {
        String xml = "<Request service=\"RoutePushService\"><Body><WaybillRoute>"
                + "<mailno>SF001</mailno><orderid>YD-RET-1-196-test</orderid>"
                + "<id>event-1</id><opCode>50</opCode><remark>快件已揽收</remark>"
                + "<acceptAddress>上海市</acceptAddress><acceptTime>2026-12-14 17:58:00</acceptTime>"
                + "</WaybillRoute></Body></Request>";

        ResponseEntity<?> response = controller.routePush("0123456789abcdef", xml, null,
                MediaType.APPLICATION_FORM_URLENCODED_VALUE);

        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(response.getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_XML);
        assertThat(response.getBody()).isEqualTo("<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                + "<Response service=\"RoutePushService\"><Head>OK</Head></Response>");
        verify(service).process(argThat(request -> request.getBody().getWaybillRoute().size() == 1
                && "SF001".equals(request.getBody().getWaybillRoute().get(0).getMailno())
                && "50".equals(request.getBody().getWaybillRoute().get(0).getOpCode())));
    }

    @Test
    void routePushRejectsInvalidTokenWithXmlErrorAcknowledgement() {
        ResponseEntity<?> response = controller.routePush("wrong-token", "<Request/>", null,
                MediaType.APPLICATION_FORM_URLENCODED_VALUE);

        assertThat(response.getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_XML);
        assertThat(response.getBody()).asString().contains("<Head>ERR</Head>");
    }
}
