package cn.iocoder.yudao.module.trade.service.price;

import cn.iocoder.yudao.framework.common.enums.CommonStatusEnum;
import cn.iocoder.yudao.framework.test.core.ut.BaseMockitoUnitTest;
import cn.iocoder.yudao.module.member.api.level.dto.MemberLevelRespDTO;
import cn.iocoder.yudao.module.product.api.sku.ProductSkuApi;
import cn.iocoder.yudao.module.product.api.sku.dto.ProductSkuRespDTO;
import cn.iocoder.yudao.module.product.api.spu.ProductSpuApi;
import cn.iocoder.yudao.module.product.api.spu.dto.ProductSpuRespDTO;
import cn.iocoder.yudao.module.promotion.api.discount.DiscountActivityApi;
import cn.iocoder.yudao.module.promotion.api.discount.dto.DiscountProductRespDTO;
import cn.iocoder.yudao.module.promotion.api.reward.RewardActivityApi;
import cn.iocoder.yudao.module.trade.service.price.calculator.TradeDiscountActivityPriceCalculator;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;

import java.util.List;

import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.when;

class TradeProductDisplayPriceTest extends BaseMockitoUnitTest {

    @InjectMocks private TradePriceServiceImpl service;
    @Mock private ProductSkuApi skuApi;
    @Mock private ProductSpuApi spuApi;
    @Mock private RewardActivityApi rewardApi;
    @Mock private DiscountActivityApi discountApi;
    @Spy private TradeDiscountActivityPriceCalculator calculator;

    @ParameterizedTest
    @CsvSource({
            "200, true, 800, 6, 800",
            "350, true, 800, 4, 650",
            "200, false, 0, 4, 800",
            "50, false, 0, 4, 950"
    })
    void calculateProductPrice_returnsIndependentOffersAndTheWinningQuote(int activityDiscount,
            boolean memberPriceEnabled, Integer memberPrice, Integer winningType, Integer winningPrice) {
        var ids = List.of(1L);
        var sku = new ProductSkuRespDTO().setSpuId(1L).setId(2L).setPrice(1000).setStock(3);
        var level = new MemberLevelRespDTO();
        level.setId(1L);
        level.setStatus(CommonStatusEnum.ENABLE.getStatus());
        level.setDiscountPercent(80);
        doReturn(level).when(calculator).getMemberLevel(7L);
        var discount = new DiscountProductRespDTO().setSkuId(2L).setId(3L);
        when(spuApi.validateSpuList(ids)).thenReturn(success(List.of(new ProductSpuRespDTO()
                .setId(1L).setMemberPriceEnabled(memberPriceEnabled))));
        when(skuApi.getAvailableSkuListBySpuId(ids)).thenReturn(success(List.of(sku)));
        when(discountApi.getMatchDiscountProductListBySkuIds(anyCollection())).thenReturn(success(List.of(discount)));
        when(rewardApi.getMatchRewardActivityListBySpuIds(ids)).thenReturn(success(List.of()));
        doReturn(activityDiscount).when(calculator).calculateActivityPrice(any(), any());

        var quote = service.calculateProductPrice(7L, ids).get(0).getSkus().get(0);

        assertThat(quote.getPrice()).isEqualTo(1000);
        assertThat(quote.getInStock()).isTrue();
        assertThat(quote.getActivityPrice()).isEqualTo(activityDiscount > 0 ? 1000 - activityDiscount : null);
        assertThat(quote.getMemberPrice()).isEqualTo(memberPrice == null || memberPrice <= 0 ? null : memberPrice);
        assertThat(quote.getPromotionPrice()).isEqualTo(winningPrice);
        assertThat(quote.getPromotionType()).isEqualTo(winningType);
    }
}
