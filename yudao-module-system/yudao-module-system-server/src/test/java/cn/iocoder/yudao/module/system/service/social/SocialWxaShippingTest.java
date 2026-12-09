package cn.iocoder.yudao.module.system.service.social;

import cn.binarywang.wx.miniapp.api.WxMaOrderShippingService;
import cn.binarywang.wx.miniapp.api.WxMaService;
import cn.binarywang.wx.miniapp.bean.shop.request.shipping.WxMaOrderCombinedShippingInfoUploadRequest;
import cn.binarywang.wx.miniapp.bean.shop.request.shipping.WxMaOrderShippingInfoGetRequest;
import cn.binarywang.wx.miniapp.bean.shop.request.shipping.WxMaOrderShippingInfoUploadRequest;
import cn.binarywang.wx.miniapp.bean.shop.response.WxMaOrderShippingInfoBaseResponse;
import cn.binarywang.wx.miniapp.bean.shop.response.WxMaOrderShippingInfoGetResponse;
import cn.binarywang.wx.miniapp.config.impl.WxMaDefaultConfigImpl;
import cn.iocoder.yudao.framework.common.enums.UserTypeEnum;
import cn.iocoder.yudao.module.system.api.social.dto.SocialWxaShippingOrderDTO;
import cn.iocoder.yudao.module.system.api.social.dto.SocialWxaShippingOrderDTO.OrderKey;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class SocialWxaShippingTest {

    private final SocialClientServiceImpl service = spy(new SocialClientServiceImpl());
    private final WxMaService wxMaService = mock(WxMaService.class);
    private final WxMaOrderShippingService shipping = mock(WxMaOrderShippingService.class);

    @Test
    void query_rejectsWrongAppBeforeUsingToken() {
        configureApp("other-app");

        var result = service.queryWxaShippingOrder("app", new OrderKey("wx-transaction", null, null));

        assertThat(result.errorCode()).isEqualTo("APP_ID_MISMATCH");
        verifyNoInteractions(shipping);
    }

    @Test
    void combinedUpload_usesVerifiedParentAndChildWithSameKeyType() throws Exception {
        configureApp("app");
        var uploaded = new WxMaOrderShippingInfoBaseResponse();
        uploaded.setErrCode(0);
        when(shipping.upload(any(WxMaOrderCombinedShippingInfoUploadRequest.class))).thenReturn(uploaded);
        var request = new SocialWxaShippingOrderDTO.Upload("app", "payer",
                new OrderKey("parent", null, null), new OrderKey("child", null, null),
                1, "SF", "tracking", "茶叶", "189****1234", "2026-12-07T15:30:00.000+08:00", null, null);

        assertThat(service.uploadWxaShippingOrder(request).errorCode()).isNull();

        var sent = ArgumentCaptor.forClass(WxMaOrderCombinedShippingInfoUploadRequest.class);
        verify(shipping).upload(sent.capture());
        assertThat(sent.getValue().getOrderKey().getTransactionId()).isEqualTo("parent");
        assertThat(sent.getValue().getSubOrders()).singleElement().satisfies(sub -> {
            assertThat(sub.getOrderKey().getTransactionId()).isEqualTo("child");
            assertThat(sub.getShippingList()).singleElement()
                    .satisfies(item -> assertThat(item.getTrackingNo()).isEqualTo("tracking"));
        });
    }

    @Test
    void splitUpload_sendsBothWaybillsOnOneOrdinaryPayment() throws Exception {
        configureApp("app");
        var uploaded = new WxMaOrderShippingInfoBaseResponse();
        uploaded.setErrCode(0);
        when(shipping.upload(any(WxMaOrderShippingInfoUploadRequest.class))).thenReturn(uploaded);
        var parcels = List.of(new SocialWxaShippingOrderDTO.ShippingParcel("SF", "first", "茶叶", "189****1234"),
                new SocialWxaShippingOrderDTO.ShippingParcel("SF", "second", "茶具", "189****1234"));
        var request = new SocialWxaShippingOrderDTO.Upload("app", "payer", new OrderKey("wx-single", null, null),
                null, 1, "SF", "second", "茶具", "189****1234", "2026-12-09T17:00:00.000+08:00", parcels, true);
        assertThat(service.uploadWxaShippingOrder(request).errorCode()).isNull();
        var sent = ArgumentCaptor.forClass(WxMaOrderShippingInfoUploadRequest.class);
        verify(shipping).upload(sent.capture());
        assertThat(sent.getValue().getDeliveryMode()).isEqualTo(2);
        assertThat(sent.getValue().getIsAllDelivered()).isTrue();
        assertThat(sent.getValue().getOrderKey().getTransactionId()).isEqualTo("wx-single");
        assertThat(sent.getValue().getShippingList()).extracting("trackingNo").containsExactly("first", "second");
    }

    @Test
    void query_normalizesWeChatOrderAndPreservesPayer() throws Exception {
        configureApp("app");
        var order = new WxMaOrderShippingInfoBaseResponse.Order();
        order.setTransactionId("wx-transaction");
        order.setOpenId("payer");
        order.setOrderState(3);
        var response = new WxMaOrderShippingInfoGetResponse();
        response.setErrCode(0);
        response.setOrder(order);
        when(shipping.get(any(WxMaOrderShippingInfoGetRequest.class))).thenReturn(response);

        var result = service.queryWxaShippingOrder("app", new OrderKey("wx-transaction", null, null));

        assertThat(result.transactionId()).isEqualTo("wx-transaction");
        assertThat(result.openId()).isEqualTo("payer");
        assertThat(result.orderState()).isEqualTo(3);
    }

    private void configureApp(String appId) {
        WxMaDefaultConfigImpl config = new WxMaDefaultConfigImpl();
        config.setAppid(appId);
        doReturn(wxMaService).when(service).getWxMaService(UserTypeEnum.MEMBER.getValue());
        when(wxMaService.getWxMaConfig()).thenReturn(config);
        when(wxMaService.getWxMaOrderShippingService()).thenReturn(shipping);
    }
}
