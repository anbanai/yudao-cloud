package cn.iocoder.yudao.module.product.dal.mysql.spu;

import cn.iocoder.yudao.framework.test.core.ut.BaseDbUnitTest;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.module.product.controller.admin.spu.vo.ProductSpuPageReqVO;
import cn.iocoder.yudao.module.product.controller.app.spu.vo.AppProductSpuPageReqVO;
import jakarta.annotation.Resource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;
import java.util.List;
import java.util.Set;
import java.util.stream.LongStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertIterableEquals;

class ProductSpuMapperTest extends BaseDbUnitTest {

    @Resource
    private ProductSpuMapper productSpuMapper;
    @Resource
    private DataSource dataSource;

    @BeforeEach
    void setTenant() {
        TenantContextHolder.setTenantId(1L);
        jdbc().update("INSERT INTO product_merchant (id, name, status, tenant_id, deleted) "
                + "VALUES (1, 'platform-merchant', 20, 1, FALSE)");
    }

    @AfterEach
    void clearTenant() {
        TenantContextHolder.clear();
    }

    @Test
    void topSales_excludesProductsBeforeLimitingResults() {
        for (long id = 1; id <= 108; id++) {
            insertSpu(id, 0, false);
        }
        jdbc().update("UPDATE product_spu SET sales_count = 109 - id");
        jdbc().update("UPDATE product_spu SET stock = 0 WHERE id = 101");
        jdbc().update("UPDATE product_spu SET status = 0 WHERE id = 102");
        jdbc().update("INSERT INTO product_merchant (id, name, status, tenant_id, deleted) "
                + "VALUES (2, 'frozen-merchant', 40, 1, FALSE)");
        jdbc().update("UPDATE product_spu SET merchant_id = 2 WHERE id = 103");
        jdbc().update("UPDATE product_spu SET tenant_id = 2 WHERE id = 104");
        jdbc().update("UPDATE product_spu SET tenant_id = 0 WHERE id = 105");
        jdbc().update("UPDATE product_spu SET virtual_sales_count = 999 WHERE id = 108");
        var excluded = LongStream.rangeClosed(1, 100).boxed().toList();

        var products = productSpuMapper.selectTopAvailableBySales(excluded, 3);
        assertIterableEquals(List.of(105L, 106L, 107L), products.stream().map(spu -> spu.getId()).toList());
        assertEquals(List.of(), productSpuMapper.selectTopAvailableBySales(List.of(), 3));
    }

    @Test
    void testAdminPageFiltersMemberShopProducts() {
        insertSpu(100L, 1, true);
        insertSpu(101L, 2, false);
        ProductSpuPageReqVO reqVO = new ProductSpuPageReqVO();
        reqVO.setTabType(ProductSpuPageReqVO.FOR_SALE);
        reqVO.setMemberShopEnabled(true);
        reqVO.setPageSize(20);

        assertIterableEquals(List.of(100L), productSpuMapper
                .selectPage(reqVO, java.util.Collections.emptySet()).getList().stream()
                .map(spu -> spu.getId()).toList());
    }

    @Test
    void testAppPageIncludesProductsWithMemberPriceEnabledInMemberShop() {
        insertSpu(100L, 1, true, false);
        insertSpu(101L, 2, false, true);
        insertSpu(102L, 3, false, false);
        AppProductSpuPageReqVO reqVO = new AppProductSpuPageReqVO();
        reqVO.setMemberShop(true);
        reqVO.setPageSize(20);

        assertIterableEquals(List.of(101L, 100L), productSpuMapper
                .selectPage(reqVO, java.util.Collections.emptySet()).getList().stream()
                .map(spu -> spu.getId()).toList());
    }

    @Test
    void testAppPage_onlyHomeSearchMatchesIntroductionAndKeyword() {
        for (long id = 100; id <= 103; id++) {
            insertSpu(id, 0, false);
        }
        jdbc().update("UPDATE product_spu SET name = '桂花乌龙茶' WHERE id = 100");
        jdbc().update("UPDATE product_spu SET introduction = '带有桂花香气' WHERE id = 101");
        jdbc().update("UPDATE product_spu SET keyword = '秋茶,金桂花香,礼盒' WHERE id = 102");
        jdbc().update("UPDATE product_spu SET description = '桂花' WHERE id = 103");
        AppProductSpuPageReqVO reqVO = new AppProductSpuPageReqVO();
        reqVO.setKeyword("桂花");

        assertEquals(List.of(100L), productSpuMapper.selectPage(reqVO, Set.of())
                .getList().stream().map(spu -> spu.getId()).toList());

        reqVO.setHomeSearch(true);
        reqVO.setPageSize(2);
        var first = productSpuMapper.selectPage(reqVO, Set.of());
        assertEquals(3L, first.getTotal());
        assertEquals(List.of(102L, 101L), first.getList().stream().map(spu -> spu.getId()).toList());
        reqVO.setPageNo(2);
        assertEquals(List.of(100L), productSpuMapper.selectPage(reqVO, Set.of())
                .getList().stream().map(spu -> spu.getId()).toList());
    }

    @Test
    void testAppPage_homeSearchRespectsCategoryAndVisibility() {
        for (long id = 100; id <= 104; id++) {
            insertSpu(id, 0, false);
        }
        jdbc().update("UPDATE product_spu SET introduction = '清香', keyword = '清香型'");
        jdbc().update("UPDATE product_spu SET category_id = 2 WHERE id = 101");
        jdbc().update("UPDATE product_spu SET status = 0 WHERE id = 102");
        jdbc().update("UPDATE product_spu SET tenant_id = 2 WHERE id = 103");
        jdbc().update("UPDATE product_spu SET merchant_id = 2 WHERE id = 104");
        AppProductSpuPageReqVO reqVO = new AppProductSpuPageReqVO();
        reqVO.setHomeSearch(true);
        reqVO.setKeyword("清香");

        var page = productSpuMapper.selectPage(reqVO, Set.of(1L));
        assertEquals(1L, page.getTotal());
        assertEquals(100L, page.getList().get(0).getId());
    }

    @Test
    void testAppPage_homeSearchIgnoresBlankKeyword() {
        insertSpu(100L, 0, false);
        AppProductSpuPageReqVO reqVO = new AppProductSpuPageReqVO();
        reqVO.setHomeSearch(true);
        reqVO.setKeyword("  ");

        assertEquals(1L, productSpuMapper.selectPage(reqVO, Set.of()).getTotal());
    }

    private void insertSpu(Long id, int sort, boolean memberShopEnabled) {
        insertSpu(id, sort, memberShopEnabled, false);
    }

    private void insertSpu(Long id, int sort, boolean memberShopEnabled, boolean memberPriceEnabled) {
        jdbc().update("INSERT INTO product_spu (id, name, keyword, introduction, description, bar_code, category_id, "
                        + "merchant_id, pic_url, unit, sort, status, spec_type, price, market_price, cost_price, stock, delivery_template_id, "
                        + "recommend_hot, recommend_benefit, recommend_best, recommend_new, recommend_good, give_integral, "
                        + "sub_commission_type, member_shop_enabled, member_price_enabled, tenant_id) "
                        + "VALUES (?, ?, '', '', '', '', 1, 1, '', 0, ?, 1, FALSE, 100, 100, 100, 1, 1, "
                        + "FALSE, FALSE, FALSE, FALSE, FALSE, 0, FALSE, ?, ?, 1)",
                id, "spu-" + id, sort, memberShopEnabled, memberPriceEnabled);
    }

    private JdbcTemplate jdbc() {
        return new JdbcTemplate(dataSource);
    }
}
