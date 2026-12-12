package cn.iocoder.yudao.module.trade.service.cart;

import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.module.product.api.sku.ProductSkuApi;
import cn.iocoder.yudao.module.product.api.sku.dto.ProductSkuRespDTO;
import cn.iocoder.yudao.module.product.api.spu.ProductSpuApi;
import cn.iocoder.yudao.module.product.api.spu.dto.ProductSpuRespDTO;
import cn.iocoder.yudao.module.trade.dal.dataobject.cart.CartDO;
import cn.iocoder.yudao.module.trade.dal.mysql.cart.CartMapper;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CartServiceMerchantVisibilityTest {

    @Test
    void getCartList_keepsUnavailableEntriesForUserRemoval() {
        CartMapper cartMapper = Mockito.mock(CartMapper.class);
        ProductSpuApi spuApi = Mockito.mock(ProductSpuApi.class);
        ProductSkuApi skuApi = Mockito.mock(ProductSkuApi.class);
        CartServiceImpl service = new CartServiceImpl();
        ReflectionTestUtils.setField(service, "cartMapper", cartMapper);
        ReflectionTestUtils.setField(service, "productSpuApi", spuApi);
        ReflectionTestUtils.setField(service, "productSkuApi", skuApi);

        CartDO cart = new CartDO().setId(1L).setSpuId(10L).setSkuId(20L).setCount(1);
        CartDO missingSku = new CartDO().setId(2L).setSpuId(11L).setSkuId(21L).setCount(1);
        CartDO available = new CartDO().setId(3L).setSpuId(11L).setSkuId(22L).setCount(1);
        when(cartMapper.selectListByUserId(1L)).thenReturn(new ArrayList<>(List.of(cart, missingSku, available)));
        when(spuApi.getAvailableSpuList(anyCollection())).thenReturn(CommonResult.success(List.of(
                new ProductSpuRespDTO().setId(11L).setStatus(1).setStock(2)
                        .setIsPreSale(true).setDeliveryDays(5))));
        when(skuApi.getAvailableSkuList(anyCollection())).thenReturn(CommonResult.success(List.of(
                new ProductSkuRespDTO().setId(22L).setSpuId(11L).setStock(2))));

        var result = service.getCartList(1L);
        assertThat(result.getValidList()).extracting("id").containsExactly(3L);
        assertThat(result.getValidList().get(0).getSpu().getIsPreSale()).isTrue();
        assertThat(result.getValidList().get(0).getSpu().getDeliveryDays()).isEqualTo(5);
        assertThat(result.getInvalidList()).extracting("id").containsExactly(2L, 1L);
        assertThat(result.getInvalidList().get(1).getSpu()).isNull();
        verify(cartMapper).selectListByUserId(1L);
        Mockito.verifyNoMoreInteractions(cartMapper);
        verify(spuApi).getAvailableSpuList(anyCollection());
        Mockito.verify(spuApi, Mockito.never()).getSpuList(anyCollection());
    }
}
