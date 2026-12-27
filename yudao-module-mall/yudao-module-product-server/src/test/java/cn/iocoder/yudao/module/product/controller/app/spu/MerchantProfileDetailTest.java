package cn.iocoder.yudao.module.product.controller.app.spu;

import cn.iocoder.yudao.framework.tenant.core.util.TenantUtils;
import cn.iocoder.yudao.framework.test.core.ut.BaseDbUnitTest;
import cn.iocoder.yudao.module.member.api.level.MemberLevelApi;
import cn.iocoder.yudao.module.member.api.user.MemberUserApi;
import cn.iocoder.yudao.module.product.api.spu.dto.ProductSpuAccessRespDTO;
import cn.iocoder.yudao.module.product.dal.dataobject.spu.ProductSpuDO;
import cn.iocoder.yudao.module.product.service.brand.ProductBrandService;
import cn.iocoder.yudao.module.product.service.history.ProductBrowseHistoryService;
import cn.iocoder.yudao.module.product.service.sku.ProductSkuService;
import cn.iocoder.yudao.module.product.service.spu.ProductSpuService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.Resource;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@Import(AppProductSpuController.class)
class MerchantProfileDetailTest extends BaseDbUnitTest {

    @Resource private AppProductSpuController controller;
    @Resource private DataSource dataSource;
    @MockBean private ProductSpuService spus;
    @MockBean private ProductSkuService skus;
    @MockBean private ProductBrandService brands;
    @MockBean private ProductBrowseHistoryService history;
    @MockBean private MemberUserApi users;
    @MockBean private MemberLevelApi levels;

    @Test
    void getSpuDetail_onlyIncludesTheVisibleStoresPublicProfile() {
        new JdbcTemplate(dataSource).update("""
                INSERT INTO product_merchant (id, name, store_name, tenant_id, status, logo_url, description) VALUES
                (11, '茶厂', '茶庄', 1, 20, '/tea.png', '高山春茶'),
                (12, '外部', null, 2, 20, '/other.png', '其他租户'),
                (13, '冻结', null, 1, 40, '/frozen.png', '冻结商家'),
                (14, '全局店', null, 0, 20, null, '  ')
                """);
        ProductSpuDO spu = new ProductSpuDO().setId(1L).setStatus(1).setSalesCount(0).setVirtualSalesCount(0)
                .setMerchantId(11L).setDescription("商品详情");
        when(spus.getAvailableSpu(1L)).thenReturn(spu);
        when(spus.checkAccess(1L, null, 1)).thenReturn(new ProductSpuAccessRespDTO().setVisible(true));
        TenantUtils.execute(1L, () -> {
            JsonNode detail = detail();
            assertThat(detail.path("merchantName").asText()).isEqualTo("茶庄");
            assertThat(detail.path("merchantLogoUrl").asText()).isEqualTo("/tea.png");
            assertThat(detail.has("merchantDescription")).isFalse();
            assertThat(detail.path("description").asText()).isEqualTo("商品详情");
            for (long id : new long[]{12L, 13L, 14L}) {
                spu.setMerchantId(id);
                JsonNode other = detail();
                assertThat(other.path("merchantName").asText("")).isEqualTo(id == 14L ? "全局店" : "");
                assertThat(other.has("merchantLogoUrl")).isFalse();
                assertThat(other.has("merchantDescription")).isFalse();
            }
        });
    }

    private JsonNode detail() {
        return new ObjectMapper().valueToTree(controller.getSpuDetail(1L).getCheckedData());
    }
}
