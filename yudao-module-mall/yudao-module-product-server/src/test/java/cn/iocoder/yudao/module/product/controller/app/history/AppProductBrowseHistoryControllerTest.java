package cn.iocoder.yudao.module.product.controller.app.history;

import cn.iocoder.yudao.framework.common.util.json.JsonUtils;
import cn.iocoder.yudao.framework.security.core.LoginUser;
import cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.framework.test.core.ut.BaseDbUnitTest;
import cn.iocoder.yudao.module.product.controller.app.history.vo.AppProductBrowseHistoryPageReqVO;
import cn.iocoder.yudao.module.product.controller.app.history.vo.AppProductBrowseHistoryRespVO;
import cn.iocoder.yudao.module.product.dal.mysql.sku.ProductSkuMapper;
import cn.iocoder.yudao.module.product.dal.mysql.spu.ProductSpuMapper;
import cn.iocoder.yudao.module.product.service.history.ProductBrowseHistoryServiceImpl;
import cn.iocoder.yudao.module.product.service.sku.ProductSkuServiceImpl;
import cn.iocoder.yudao.module.product.service.spu.ProductSpuServiceImpl;
import jakarta.annotation.Resource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;

import javax.sql.DataSource;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;

import static org.assertj.core.api.Assertions.assertThat;

@Import(ProductBrowseHistoryServiceImpl.class)
class AppProductBrowseHistoryControllerTest extends BaseDbUnitTest {

    @Resource private DataSource dataSource;
    @Resource private ProductBrowseHistoryServiceImpl history;
    @Resource private ProductSpuMapper spuMapper;
    @Resource private ProductSkuMapper skuMapper;
    private final AppProductBrowseHistoryController controller = new AppProductBrowseHistoryController();
    private final LocalDateTime today = LocalDate.now(ZoneId.of("Asia/Shanghai")).atStartOfDay();
    private JdbcTemplate jdbc;

    @BeforeEach
    void setUp() {
        TenantContextHolder.setTenantId(1L);
        SecurityFrameworkUtils.setLoginUser(new LoginUser().setId(7L), new MockHttpServletRequest());
        var spuService = new ProductSpuServiceImpl();
        ReflectionTestUtils.setField(spuService, "productSpuMapper", spuMapper);
        var skuService = new ProductSkuServiceImpl();
        ReflectionTestUtils.setField(skuService, "productSkuMapper", skuMapper);
        ReflectionTestUtils.setField(controller, "productBrowseHistoryService", history);
        ReflectionTestUtils.setField(controller, "productSpuService", spuService);
        ReflectionTestUtils.setField(controller, "productSkuService", skuService);
        jdbc = new JdbcTemplate(dataSource);
        jdbc.update("INSERT INTO product_merchant (id, name, status, tenant_id, deleted) VALUES (1, '店铺', 20, 1, FALSE)");
    }

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
        TenantContextHolder.clear();
    }

    @Test
    void testPage_filtersBeforePagingAndOrdersByBrowseTimeThenId() {
        browse(1, today);
        browse(2, today);
        browse(3, today.minusDays(1));
        browse(4, today);
        browse(5, today);
        jdbc.update("UPDATE product_spu SET status = 0 WHERE id = 4");
        jdbc.update("UPDATE product_spu SET deleted = TRUE WHERE id = 5");
        jdbc.update("UPDATE product_spu SET stock = 0 WHERE id = 2");
        var req = new AppProductBrowseHistoryPageReqVO();
        req.setPageSize(2);
        var page = controller.getBrowseHistoryPage(req).getCheckedData();
        assertThat(page.getTotal()).isEqualTo(3);
        assertThat(page.getList()).extracting(AppProductBrowseHistoryRespVO::getSpuId).containsExactly(2L, 1L);
        assertThat(page.getList().get(0).getStock()).isZero();
        req.setPageNo(2);
        assertThat(controller.getBrowseHistoryPage(req).getCheckedData().getList())
                .extracting(AppProductBrowseHistoryRespVO::getSpuId).containsExactly(3L);
    }

    @Test
    void testPage_limitsRangeAndRespectsHiddenAndOtherUsers() {
        browse(1, today.minusDays(29));
        browse(2, today.minusDays(29).minusSeconds(1));
        browse(3, today);
        browse(4, today);
        browse(5, today);
        jdbc.update("UPDATE product_browse_history SET user_deleted = TRUE WHERE id = 4");
        jdbc.update("UPDATE product_browse_history SET user_id = 8 WHERE id = 5");
        var req = new AppProductBrowseHistoryPageReqVO();
        req.setCreateTime(new LocalDateTime[]{today.minusDays(50), today});
        assertThat(controller.getBrowseHistoryPage(req).getCheckedData().getList())
                .extracting(AppProductBrowseHistoryRespVO::getSpuId).containsExactly(3L, 1L);
        req.setCreateTime(new LocalDateTime[]{today, today});
        assertThat(controller.getBrowseHistoryPage(req).getCheckedData().getTotal()).isOne();
    }

    @Test
    void testPage_keepsLatestHundredAndMovesRevisitedProductToFront() {
        for (int id = 1; id <= 100; id++) {
            browse(id, today.minusDays(1).plusMinutes(id));
        }
        history.createBrowseHistory(7L, 2L);
        insertProduct(101);
        history.createBrowseHistory(7L, 101L);

        var req = new AppProductBrowseHistoryPageReqVO();
        req.setPageSize(100);
        var page = controller.getBrowseHistoryPage(req).getCheckedData();
        assertThat(page.getTotal()).isEqualTo(100);
        assertThat(page.getList()).extracting(AppProductBrowseHistoryRespVO::getSpuId)
                .startsWith(101L, 2L).doesNotHaveDuplicates().doesNotContain(1L);
    }

    @Test
    void testPage_returnsTimeAndSkuForCart() {
        browse(1, today);
        jdbc.update("INSERT INTO product_sku (id, spu_id, properties, price, market_price, cost_price, bar_code, "
                + "pic_url, stock, weight, volume, first_brokerage_price, second_brokerage_price, sales_count, tenant_id) "
                + "VALUES (11, 1, '[]', 100, 120, 80, '', '', 10, 0, 0, 0, 0, 0, 1)");
        var item = controller.getBrowseHistoryPage(new AppProductBrowseHistoryPageReqVO()).getCheckedData().getList().get(0);
        var json = JsonUtils.parseTree(JsonUtils.toJsonString(item));
        assertThat(json.hasNonNull("createTime")).isTrue();
        assertThat(json.path("specType").asBoolean(true)).isFalse();
        assertThat(json.at("/skus/0/id").asLong()).isEqualTo(11);
        assertThat(json.at("/skus/0/stock").asInt()).isEqualTo(10);
    }

    private void browse(long id, LocalDateTime time) {
        insertProduct(id);
        jdbc.update("INSERT INTO product_browse_history (id, user_id, spu_id, create_time) VALUES (?, 7, ?, ?)", id, id, time);
    }

    private void insertProduct(long id) {
        jdbc.update("INSERT INTO product_spu (id, name, keyword, introduction, description, bar_code, category_id, "
                + "merchant_id, pic_url, unit, sort, status, spec_type, price, market_price, cost_price, stock, "
                + "delivery_template_id, recommend_hot, recommend_benefit, recommend_best, recommend_new, "
                + "recommend_good, give_integral, sub_commission_type, tenant_id) "
                + "VALUES (?, '茶', '', '', '', '', 1, 1, '', 0, 0, 1, FALSE, 100, 100, 100, 10, 1, FALSE, FALSE, "
                + "FALSE, FALSE, FALSE, 0, FALSE, 1)", id);
    }
}
