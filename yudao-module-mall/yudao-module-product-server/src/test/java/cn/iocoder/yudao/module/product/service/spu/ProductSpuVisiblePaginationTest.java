package cn.iocoder.yudao.module.product.service.spu;

import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.module.member.api.level.MemberLevelApi;
import cn.iocoder.yudao.module.member.api.user.MemberUserApi;
import cn.iocoder.yudao.module.product.controller.app.spu.vo.AppProductSpuPageReqVO;
import cn.iocoder.yudao.module.product.dal.dataobject.sku.ProductSkuDO;
import cn.iocoder.yudao.module.product.dal.dataobject.spu.ProductSpuDO;
import cn.iocoder.yudao.module.product.dal.mysql.spu.ProductSpuMapper;
import cn.iocoder.yudao.module.product.enums.spu.ProductSpuStatusEnum;
import cn.iocoder.yudao.module.product.service.group.ProductGroupService;
import cn.iocoder.yudao.module.product.service.sku.ProductSkuService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.LongStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ProductSpuVisiblePaginationTest {

    @AfterEach
    void clearTenant() {
        TenantContextHolder.clear();
    }

    @Test
    void filtersAcrossScannerBoundaryAndReturnsVisiblePageWithExactTotal() {
        ProductSpuServiceImpl service = createService(205, 200L);

        AppProductSpuPageReqVO req = new AppProductSpuPageReqVO();
        req.setPageNo(67);
        req.setPageSize(3);
        req.setGroupIds(List.of(15L));
        PageResult<ProductSpuDO> page = service.getVisibleSpuPage(req, null);

        assertThat(page.getTotal()).isEqualTo(204);
        assertThat(page.getList()).extracting(ProductSpuDO::getId).containsExactly(199L, 201L, 202L);
    }

    @Test
    void memberShopIncludesProductsWithMemberPriceEnabled() {
        ProductSpuServiceImpl service = createService(3, 0L, true);

        AppProductSpuPageReqVO req = new AppProductSpuPageReqVO();
        req.setMemberShop(true);
        req.setPageSize(10);
        PageResult<ProductSpuDO> page = service.getVisibleSpuPage(req, null);

        assertThat(page.getTotal()).isEqualTo(2);
        assertThat(page.getList()).extracting(ProductSpuDO::getId).containsExactly(1L, 2L);
    }

    @Test
    void returnsExactTotalForOutOfRangeVisiblePage() {
        ProductSpuServiceImpl service = createService(205, 200L);

        AppProductSpuPageReqVO req = new AppProductSpuPageReqVO();
        req.setPageNo(69);
        req.setPageSize(3);
        PageResult<ProductSpuDO> page = service.getVisibleSpuPage(req, null);

        assertThat(page.getTotal()).isEqualTo(204);
        assertThat(page.getList()).isEmpty();
    }

    private ProductSpuServiceImpl createService(int count, long restrictedId) {
        return createService(count, restrictedId, false);
    }

    private ProductSpuServiceImpl createService(int count, long restrictedId, boolean memberShop) {
        TenantContextHolder.setTenantId(1L);
        ProductSpuServiceImpl service = new ProductSpuServiceImpl();
        ProductSpuMapper mapper = mock(ProductSpuMapper.class);
        ProductGroupService groups = mock(ProductGroupService.class);
        ReflectionTestUtils.setField(service, "productSpuMapper", mapper);
        ReflectionTestUtils.setField(service, "productGroupService", groups);
        ReflectionTestUtils.setField(service, "memberUserApi", mock(MemberUserApi.class));
        ReflectionTestUtils.setField(service, "memberLevelApi", mock(MemberLevelApi.class));
        ProductSkuService skus = mock(ProductSkuService.class);
        ReflectionTestUtils.setField(service, "productSkuService", skus);

        List<ProductSpuDO> all = LongStream.rangeClosed(1, count).mapToObj(id -> {
            ProductSpuDO spu = new ProductSpuDO();
            spu.setId(id);
            spu.setStatus(ProductSpuStatusEnum.ENABLE.getStatus());
            return spu;
        }).collect(Collectors.toList());
        if (restrictedId > 0) all.get((int) restrictedId - 1).setBuyLimitLevel("L0");
        if (memberShop) {
            all.get(0).setMemberShopEnabled(true);
            all.get(1).setMemberPriceEnabled(true);
            when(skus.getAvailableSkuListBySpuId(anyCollection())).thenReturn(List.of(
                    new ProductSkuDO().setSpuId(1L).setPrice(100),
                    new ProductSkuDO().setSpuId(2L).setPrice(100)));
        }
        when(groups.getGroupIdsBySpuId(anyLong())).thenReturn(Collections.emptyList());
        when(mapper.selectPage(any(AppProductSpuPageReqVO.class), anySet())).thenAnswer(invocation -> {
            AppProductSpuPageReqVO req = invocation.getArgument(0);
            if (req.getGroupIds() != null) {
                assertThat(req.getGroupIds()).containsExactly(15L);
            }
            int start = (req.getPageNo() - 1) * req.getPageSize();
            int end = Math.min(start + req.getPageSize(), all.size());
            List<ProductSpuDO> list = start >= all.size() ? Collections.emptyList() : all.subList(start, end);
            return new PageResult<>(new ArrayList<>(list), (long) all.size());
        });
        return service;
    }
}
