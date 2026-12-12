package cn.iocoder.yudao.module.promotion.controller.app.point;

import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.test.core.ut.BaseDbUnitTest;
import cn.iocoder.yudao.module.product.api.sku.ProductSkuApi;
import cn.iocoder.yudao.module.product.api.sku.dto.ProductSkuRespDTO;
import cn.iocoder.yudao.module.product.api.spu.ProductSpuApi;
import cn.iocoder.yudao.module.product.api.spu.dto.ProductSpuRespDTO;
import cn.iocoder.yudao.module.promotion.controller.admin.point.PointActivityController;
import cn.iocoder.yudao.module.promotion.controller.admin.point.vo.activity.PointActivitySaveReqVO;
import cn.iocoder.yudao.module.promotion.controller.admin.point.vo.product.PointProductSaveReqVO;
import cn.iocoder.yudao.module.promotion.controller.app.point.vo.AppPointActivityPageReqVO;
import cn.iocoder.yudao.module.promotion.service.point.PointActivityServiceImpl;
import cn.iocoder.yudao.module.promotion.dal.dataobject.point.PointActivityDO;
import cn.iocoder.yudao.module.promotion.dal.dataobject.point.PointProductDO;
import cn.iocoder.yudao.module.promotion.dal.mysql.point.PointActivityMapper;
import cn.iocoder.yudao.module.promotion.dal.mysql.point.PointProductMapper;
import jakarta.annotation.Resource;
import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@Import({PointActivityController.class, AppPointActivityController.class, PointActivityServiceImpl.class})
class PointActivityStorefrontTest extends BaseDbUnitTest {

    @Resource
    private PointActivityController admin;
    @Resource
    private AppPointActivityController app;
    @Resource
    private PointActivityMapper mapper;
    @Resource
    private PointProductMapper productMapper;
    @MockBean
    private ProductSkuApi skuApi;
    @MockBean
    private ProductSpuApi spuApi;

    @Test
    void testEmptyProductConfiguration_hiddenFromStorefront() {
        var request = new PointActivitySaveReqVO().setSpuId(103L).setSort(0).setProducts(List.of());
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            assertThat(factory.getValidator().validate(request))
                    .anyMatch(violation -> violation.getPropertyPath().toString().equals("products"));
        }
        var orphan = new PointActivityDO().setSpuId(103L).setStatus(0).setSort(0).setStock(0).setTotalStock(0);
        mapper.insert(orphan);
        when(spuApi.getAvailableSpuList(any())).thenReturn(CommonResult.success(List.of(new ProductSpuRespDTO().setId(103L))));
        assertThat(app.getPointActivity(orphan.getId()).getCheckedData()).isNull();
        assertThat(app.getPointActivityPage(new AppPointActivityPageReqVO()).getCheckedData().getList()).isEmpty();
        assertThat(app.getCombinationActivityListByIds(List.of(orphan.getId())).getCheckedData()).isEmpty();
    }

    @Test
    void testPointProduct_zeroPoint_isRejectedByValidation() {
        var request = new PointActivitySaveReqVO().setSpuId(103L).setSort(0).setProducts(List.of(
                new PointProductSaveReqVO().setSkuId(208L).setStock(1).setCount(1).setPoint(0).setPrice(0)
        ));
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var violations = factory.getValidator().validate(request);
            assertThat(violations)
                    .anyMatch(violation -> violation.getPropertyPath().toString().equals("products[0].point"));
            assertThat(violations)
                    .noneMatch(violation -> violation.getPropertyPath().toString().matches(
                            "products\\[0\\]\\.(activityId|spuId|activityStatus)"));
        }
    }

    @Test
    void testZeroPointProduct_isHiddenFromStorefront() {
        var activity = new PointActivityDO().setSpuId(103L).setStatus(0).setSort(0).setStock(1).setTotalStock(1);
        mapper.insert(activity);
        productMapper.insert(new PointProductDO().setActivityId(activity.getId()).setSpuId(103L).setSkuId(208L)
                .setCount(1).setPoint(0).setPrice(0).setStock(1).setActivityStatus(0));
        when(spuApi.getAvailableSpuList(any())).thenReturn(CommonResult.success(List.of(new ProductSpuRespDTO().setId(103L))));

        assertThat(app.getPointActivity(activity.getId()).getCheckedData()).isNull();
        assertThat(app.getCombinationActivityListByIds(List.of(activity.getId())).getCheckedData()).isEmpty();
    }

    @Test
    void testPage_equalSortAndEmptyFilteredPage() {
        var spu = new ProductSpuRespDTO().setId(103L).setName("茶器");
        when(spuApi.getAvailableSpuList(any())).thenReturn(CommonResult.success(List.of(spu)));
        when(skuApi.getAvailableSkuListBySpuId(any())).thenReturn(CommonResult.success(
                List.of(new ProductSkuRespDTO().setId(208L).setSpuId(103L))));
        var product = new PointProductSaveReqVO().setSkuId(208L).setStock(1)
                .setCount(1).setPoint(5).setPrice(0);
        Long visibleId = admin.createPointActivity(new PointActivitySaveReqVO()
                .setSpuId(103L).setSort(0).setProducts(List.of(product))).getCheckedData();
        mapper.insert(new PointActivityDO().setSpuId(103L).setStatus(0).setSort(0).setStock(0).setTotalStock(0));

        var request = new AppPointActivityPageReqVO();
        request.setPageSize(1);
        var first = app.getPointActivityPage(request).getCheckedData();
        assertThat(first.getList()).isEmpty();
        assertThat(first.getTotal()).isEqualTo(2L);
        request.setPageNo(2);
        assertThat(app.getPointActivityPage(request).getCheckedData().getList())
                .singleElement().satisfies(card -> assertThat(card.getId()).isEqualTo(visibleId));
    }

    @Test
    void testCreateActivity_publishedListHomeCardAndDetail() {
        var spu = new ProductSpuRespDTO().setId(103L).setName("茶器").setIntroduction("盖碗").setPicUrl("/teapot.png");
        when(spuApi.getAvailableSpuList(any())).thenReturn(CommonResult.success(List.of(spu)));
        when(skuApi.getAvailableSkuListBySpuId(any())).thenReturn(CommonResult.success(
                List.of(new ProductSkuRespDTO().setId(208L).setSpuId(103L))));
        var product = new PointProductSaveReqVO().setSkuId(208L).setStock(6)
                .setCount(1).setPoint(500).setPrice(0);
        Long id = admin.createPointActivity(new PointActivitySaveReqVO()
                .setSpuId(103L).setSort(1).setProducts(List.of(product))).getCheckedData();

        var page = app.getPointActivityPage(new AppPointActivityPageReqVO()).getCheckedData();
        assertThat(page.getList()).singleElement().satisfies(card -> {
            assertThat(card.getId()).isEqualTo(id);
            assertThat(card.getSpuId()).isEqualTo(103L);
            assertThat(card.getIntroduction()).isEqualTo("盖碗");
            assertThat(card.getPicUrl()).isEqualTo("/teapot.png");
        });
        var home = app.getCombinationActivityListByIds(List.of(id)).getCheckedData();
        assertThat(home).singleElement().satisfies(card -> assertThat(card.getId()).isEqualTo(id));
        var detail = app.getPointActivity(id).getCheckedData();
        assertThat(detail.getSpuId()).isEqualTo(103L);
        assertThat(detail.getProducts()).singleElement().satisfies(sku -> {
            assertThat(sku.getSkuId()).isEqualTo(208L);
            assertThat(sku.getPoint()).isEqualTo(500);
        });

        when(skuApi.getAvailableSkuListBySpuId(any())).thenReturn(CommonResult.success(List.of(
                new ProductSkuRespDTO().setId(208L).setSpuId(103L),
                new ProductSkuRespDTO().setId(209L).setSpuId(103L))));
        var added = new PointProductSaveReqVO().setSkuId(209L).setStock(2)
                .setCount(1).setPoint(400).setPrice(0);
        admin.updatePointActivity(new PointActivitySaveReqVO().setId(id)
                .setSpuId(103L).setSort(1).setProducts(List.of(product, added)));
        var edited = app.getPointActivity(id).getCheckedData();
        assertThat(edited.getProducts()).hasSize(2);
        assertThat(edited.getPoint()).isEqualTo(400);

        admin.closeSeckillActivity(id);
        assertThat(app.getPointActivityPage(new AppPointActivityPageReqVO()).getCheckedData().getList()).isEmpty();
        assertThat(app.getCombinationActivityListByIds(List.of(id)).getCheckedData()).isEmpty();
        assertThat(app.getPointActivity(id).getCheckedData()).isNull();
    }
}
