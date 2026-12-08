package cn.iocoder.yudao.module.product.service.sku;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ProductMemberPriceUtilsTest {

    @Test
    void returnsPriceForConfiguredLevelOnly() {
        Map<Long, Integer> prices = Map.of(10L, 850, 20L, 900);

        assertThat(ProductMemberPriceUtils.getPrice(prices, 10L)).isEqualTo(850);
        assertThat(ProductMemberPriceUtils.getPrice(prices, 99L)).isNull();
        assertThat(ProductMemberPriceUtils.getPrice(prices, null)).isNull();
    }

    @Test
    void requiresMemberPriceToBePositiveAndBelowDailyPrice() {
        assertThatThrownBy(() -> ProductMemberPriceUtils.validatePrice(1000, Map.of(10L, 1000)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ProductMemberPriceUtils.validatePrice(1000, Map.of(10L, 0)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ProductMemberPriceUtils.validatePrice(1000, Map.of(0L, 800)))
                .isInstanceOf(IllegalArgumentException.class);

        ProductMemberPriceUtils.validatePrice(1000, Map.of(10L, 800));
    }

}
