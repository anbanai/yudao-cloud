package cn.iocoder.yudao.module.promotion.convert.combination;

import cn.iocoder.yudao.module.product.api.spu.dto.ProductSpuRespDTO;
import cn.iocoder.yudao.module.promotion.dal.dataobject.combination.CombinationActivityDO;
import cn.iocoder.yudao.module.promotion.dal.dataobject.combination.CombinationProductDO;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CombinationActivityConvertTest {

    @Test
    void testConvertAppList_matchesStockBySpuId() {
        var activities = List.of(new CombinationActivityDO().setId(1L).setSpuId(2L));
        var products = List.of(new CombinationProductDO().setActivityId(1L).setCombinationPrice(100));
        var spus = List.of(new ProductSpuRespDTO().setId(1L).setStock(5),
                new ProductSpuRespDTO().setId(2L).setStock(0));

        var result = CombinationActivityConvert.INSTANCE.convertAppList(activities, products, spus);

        assertEquals(0, result.get(0).getStock());
    }

}
