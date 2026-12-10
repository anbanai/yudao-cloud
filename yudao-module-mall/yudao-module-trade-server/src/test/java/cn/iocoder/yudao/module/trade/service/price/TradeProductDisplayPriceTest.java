package cn.iocoder.yudao.module.trade.service.price;

import cn.iocoder.yudao.framework.test.core.ut.BaseMockitoUnitTest;
import cn.iocoder.yudao.module.product.api.sku.ProductSkuApi;
import cn.iocoder.yudao.module.product.api.sku.dto.ProductSkuRespDTO;
import cn.iocoder.yudao.module.product.api.spu.ProductSpuApi;
import cn.iocoder.yudao.module.promotion.api.discount.DiscountActivityApi;
import cn.iocoder.yudao.module.promotion.api.discount.dto.DiscountProductRespDTO;
import cn.iocoder.yudao.module.promotion.api.reward.RewardActivityApi;
import cn.iocoder.yudao.module.trade.service.price.calculator.TradeDiscountActivityPriceCalculator;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;

import java.util.List;

import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.when;

class TradeProductDisplayPriceTest extends BaseMockitoUnitTest {

    @InjectMocks private TradePriceServiceImpl service;
    @Mock private ProductSkuApi skuApi;
    @Mock private ProductSpuApi spuApi;
    @Mock private RewardActivityApi rewardApi;
    @Mock private DiscountActivityApi discountApi;
    @Mock private TradeDiscountActivityPriceCalculator calculator;

    @ParameterizedTest
    @CsvSource({"200, 350, 6, 650", "350, 200, 4, 650", "200, 200, 6, 800", "0, 0, , "})
    void calculateProductPrice_returnsIndependentOffersAndTheWinningQuote(int activityDiscount, int memberDiscount,
                                                                         Integer winningType, Integer winningPrice) {
        var ids = List.of(1L);
        var sku = new ProductSkuRespDTO().setSpuId(1L).setId(2L).setPrice(1000).setStock(3);
        var discount = new DiscountProductRespDTO().setSkuId(2L).setId(3L);
        when(spuApi.validateSpuList(ids)).thenReturn(success(List.of()));
        when(skuApi.getAvailableSkuListBySpuId(ids)).thenReturn(success(List.of(sku)));
        when(discountApi.getMatchDiscountProductListBySkuIds(anyCollection())).thenReturn(success(List.of(discount)));
        when(rewardApi.getMatchRewardActivityListBySpuIds(ids)).thenReturn(success(List.of()));
        when(calculator.calculateActivityPrice(any(), any())).thenReturn(activityDiscount);
        when(calculator.calculateVipPrice(any(), any())).thenReturn(memberDiscount);

        var quote = service.calculateProductPrice(7L, ids).get(0).getSkus().get(0);

        assertThat(quote.getPrice()).isEqualTo(1000);
        assertThat(quote.getInStock()).isTrue();
        assertThat(quote.getActivityPrice()).isEqualTo(activityDiscount > 0 ? 1000 - activityDiscount : null);
        assertThat(quote.getMemberPrice()).isEqualTo(memberDiscount > 0 ? 1000 - memberDiscount : null);
        assertThat(quote.getPromotionPrice()).isEqualTo(winningPrice);
        assertThat(quote.getPromotionType()).isEqualTo(winningType);
    }
}
