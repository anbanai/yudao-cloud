package cn.iocoder.yudao.module.product.convert.favorite;

import cn.iocoder.yudao.module.product.dal.dataobject.favorite.ProductFavoriteDO;
import cn.iocoder.yudao.module.product.dal.dataobject.spu.ProductSpuDO;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class ProductFavoriteConvertTest {

    @Test
    void testConvertList_preservesZeroAndMissingStock() {
        var favorites = List.of(new ProductFavoriteDO().setSpuId(1L), new ProductFavoriteDO().setSpuId(2L));
        var spus = List.of(new ProductSpuDO().setId(1L).setStock(0));

        var result = ProductFavoriteConvert.INSTANCE.convertList(favorites, spus);

        assertEquals(0, result.get(0).getStock());
        assertNull(result.get(1).getStock());
    }

}
