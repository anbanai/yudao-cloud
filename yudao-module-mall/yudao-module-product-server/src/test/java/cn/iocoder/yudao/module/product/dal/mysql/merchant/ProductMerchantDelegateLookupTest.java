package cn.iocoder.yudao.module.product.dal.mysql.merchant;

import cn.iocoder.yudao.framework.tenant.core.util.TenantUtils;
import cn.iocoder.yudao.framework.test.core.ut.BaseDbUnitTest;
import cn.iocoder.yudao.module.product.dal.dataobject.merchant.ProductMerchantDO;
import jakarta.annotation.Resource;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ProductMerchantDelegateLookupTest extends BaseDbUnitTest {

    @Resource
    private ProductMerchantMapper merchantMapper;
    @Resource
    private DataSource dataSource;

    @Test
    void listsOnlyRequestedApprovedStoresVisibleToTradingTenant() {
        new JdbcTemplate(dataSource).update("""
                INSERT INTO product_merchant (id, name, tenant_id, status) VALUES
                (11, '可选店', 1, 20), (12, '其他租户', 2, 20), (13, '冻结店', 1, 40),
                (14, '全局店', 0, 20), (15, '未开启代发', 1, 20), (16, '平台自营', 1, 20)
                """);
        var merchants = TenantUtils.execute(1L, () ->
                merchantMapper.selectAvailableNames(List.of(11L, 12L, 13L, 14L, 16L)));
        assertThat(merchants).extracting(ProductMerchantDO::getId).containsExactlyInAnyOrder(11L, 14L);
        assertThat(merchantMapper.selectAvailableNames(List.of())).isEmpty();
    }
}
