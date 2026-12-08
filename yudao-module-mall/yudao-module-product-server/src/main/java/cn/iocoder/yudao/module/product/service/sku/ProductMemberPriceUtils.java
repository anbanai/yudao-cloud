package cn.iocoder.yudao.module.product.service.sku;

import java.util.Map;

public final class ProductMemberPriceUtils {

    private ProductMemberPriceUtils() {
    }

    public static Integer getPrice(Map<Long, Integer> prices, Long levelId) {
        if (prices == null || levelId == null) {
            return null;
        }
        return prices.get(levelId);
    }

    public static void validatePrice(Integer dailyPrice, Map<Long, Integer> prices) {
        if (prices == null) {
            return;
        }
        prices.forEach((levelId, price) -> {
            if (levelId == null || levelId <= 0 || price == null || price <= 0
                    || dailyPrice == null || dailyPrice <= 0 || price >= dailyPrice) {
                throw new IllegalArgumentException("会员价必须大于 0 且低于日常价，会员等级编号必须有效");
            }
        });
    }

}
