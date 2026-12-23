package cn.iocoder.yudao.module.product.convert.spu;

import cn.iocoder.yudao.module.product.dal.dataobject.sku.ProductSkuDO;
import cn.iocoder.yudao.module.product.dal.dataobject.spu.ProductSpuDO;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ProductSpuConvertTest {

    @Test
    void testConvert_namesEachSkuBySpecification() {
        var spu = new ProductSpuDO().setName("普洱茶").setSpecType(true);
        var first = new ProductSkuDO().setProperties(List.of(
                new ProductSkuDO.Property(1L, "规格", 11L, "250克X1砖")));
        var second = new ProductSkuDO().setProperties(List.of(
                new ProductSkuDO.Property(1L, "规格", 12L, "250克X1砖拍3发4砖")));

        var skus = ProductSpuConvert.INSTANCE.convert(spu, List.of(first, second)).getSkus();

        assertEquals("250克X1砖", skus.get(0).getName());
        assertEquals("250克X1砖拍3发4砖", skus.get(1).getName());
    }

    @Test
    void testConvert_joinsNonBlankValuesInDisplayOrder() {
        var spu = new ProductSpuDO().setName("茶杯").setSpecType(true);
        var sku = new ProductSkuDO().setProperties(List.of(
                new ProductSkuDO.Property(2L, "颜色", 21L, "青色"),
                new ProductSkuDO.Property(3L, "款式", 31L, " "),
                new ProductSkuDO.Property(1L, "容量", 11L, "500ml")));

        var detail = ProductSpuConvert.INSTANCE.convert(spu, List.of(sku));

        assertEquals("青色 / 500ml", detail.getSkus().get(0).getName());
    }

    @Test
    void testConvert_usesProductNameForDefaultSpecification() {
        var spu = new ProductSpuDO().setName("普洱茶").setSpecType(false);
        var sku = new ProductSkuDO().setProperties(List.of(new ProductSkuDO.Property(0L, "默认", 0L, "默认")));

        var detail = ProductSpuConvert.INSTANCE.convert(spu, List.of(sku));

        assertEquals("普洱茶", detail.getSkus().get(0).getName());
    }

    @Test
    void testConvert_usesProductNameWhenPropertiesAreMissing() {
        var spu = new ProductSpuDO().setName("普洱茶").setSpecType(true);

        var detail = ProductSpuConvert.INSTANCE.convert(spu, List.of(new ProductSkuDO()));

        assertEquals("普洱茶", detail.getSkus().get(0).getName());
    }
}
