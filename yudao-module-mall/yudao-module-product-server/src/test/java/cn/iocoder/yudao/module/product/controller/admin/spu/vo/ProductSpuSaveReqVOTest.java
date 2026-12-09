package cn.iocoder.yudao.module.product.controller.admin.spu.vo;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.constraints.NotNull;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.ParameterizedType;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class ProductSpuSaveReqVOTest {

    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    @Test
    void testSkuOptionalPricesDefaultToNull() throws Exception {
        ObjectMapper mapper = new ObjectMapper();
        for (String json : List.of("{}", "{\"marketPrice\":null,\"costPrice\":null}")) {
            ProductSkuSaveReqVO sku = mapper.readValue(json, ProductSkuSaveReqVO.class);
            assertNull(sku.getMarketPrice());
            assertNull(sku.getCostPrice());
        }
        ProductSkuSaveReqVO sku = mapper.readValue("{\"marketPrice\":1200,\"costPrice\":350}", ProductSkuSaveReqVO.class);
        assertEquals(1200, sku.getMarketPrice());
        assertEquals(350, sku.getCostPrice());
    }

    @Test
    void testSkuOptionalPricesRejectNegativeAmounts() {
        for (String field : List.of("marketPrice", "costPrice")) {
            assertEquals(1, validator.validateValue(ProductSkuSaveReqVO.class, field, -1).size());
            assertEquals(0, validator.validateValue(ProductSkuSaveReqVO.class, field, 0).size());
        }
    }

    @Test
    void testGroupIdsIsOptionalWithoutChangingRequiredCategory() throws NoSuchFieldException {
        Field categoryIdField = ProductSpuSaveReqVO.class.getDeclaredField("categoryId");
        assertNotNull(categoryIdField.getAnnotation(NotNull.class));

        Field groupIdsField = Arrays.stream(ProductSpuSaveReqVO.class.getDeclaredFields())
                .filter(field -> field.getName().equals("groupIds"))
                .findFirst().orElse(null);
        assertNotNull(groupIdsField, "商品保存请求应提供可选的 groupIds");
        assertEquals(List.class, groupIdsField.getType());
        assertEquals(Long.class, ((ParameterizedType) groupIdsField.getGenericType()).getActualTypeArguments()[0]);
        assertNull(groupIdsField.getAnnotation(NotNull.class));

        Field responseGroupIdsField = ProductSpuRespVO.class.getDeclaredField("groupIds");
        assertEquals(List.class, responseGroupIdsField.getType());
    }

    @Test
    void testDescriptionMayBeEmpty() {
        var request = new ProductSpuSaveReqVO().setDescription("");

        assertFalse(validator.validate(request).stream()
                .anyMatch(violation -> violation.getPropertyPath().toString().equals("description")));

        request.setDescription(null);
        assertFalse(validator.validate(request).stream()
                .anyMatch(violation -> violation.getPropertyPath().toString().equals("description")));
    }

}
