package cn.iocoder.yudao.module.product.api.spu;

import cn.iocoder.yudao.module.product.controller.admin.spu.vo.ProductSpuPageReqVO;
import cn.iocoder.yudao.module.product.dal.mysql.spu.ProductSpuMapper;
import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.common.util.object.BeanUtils;
import cn.iocoder.yudao.module.product.api.spu.dto.ProductSpuRespDTO;
import cn.iocoder.yudao.module.product.api.spu.dto.ProductSpuAccessRespDTO;
import cn.iocoder.yudao.module.product.dal.dataobject.spu.ProductSpuDO;
import cn.iocoder.yudao.module.product.service.spu.ProductSpuService;
import cn.iocoder.yudao.module.product.service.merchant.ProductMerchantService;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.RestController;

import jakarta.annotation.Resource;
import java.util.Collection;
import java.util.List;

import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;

/**
 * 商品 SPU API 接口实现类
 *
 * @author LeeYan9
 * @since 2022-09-06
 */
@RestController // 提供 RESTful API 接口，给 Feign 调用
@Validated
public class ProductSpuApiImpl implements ProductSpuApi {

    @Resource
    private ProductSpuService spuService;
    @Resource
    private ProductSpuMapper spuMapper;

    @Override
    public CommonResult<java.util.Map<Long, Long>> getTemplateUsage(Collection<Long> templateIds) {
        var counts = new java.util.HashMap<Long, Long>();
        if (!templateIds.isEmpty()) {
            spuMapper.countByTemplateIds(templateIds).forEach(row ->
                    counts.put(row.getTemplateId(), row.getCount()));
        }
        return success(counts);
    }


    @Resource
    private ProductMerchantService merchantService;

    @Override
    public CommonResult<List<ProductSpuRespDTO>> getSpuList(Collection<Long> ids) {
        List<ProductSpuDO> spus = spuService.getSpuList(ids);
        spus.forEach(spu -> spu.setGroupIds(spuService.getGroupIds(spu.getId())));
        return success(convertWithMerchant(spus));
    }

    @Override
    public CommonResult<List<ProductSpuRespDTO>> getAvailableSpuList(Collection<Long> ids) {
        List<ProductSpuDO> spus = spuService.getAvailableSpuList(ids);
        return success(convertWithMerchant(spus));
    }

    @Override
    public CommonResult<List<ProductSpuRespDTO>> getTopActualSalesSpuList(Collection<Long> categoryIds, Integer limit) {
        ProductSpuPageReqVO reqVO = new ProductSpuPageReqVO();
        reqVO.setPageNo(1);
        reqVO.setPageSize(Math.min(Math.max(limit == null ? 3 : limit, 1), 100));
        reqVO.setTabType(ProductSpuPageReqVO.FOR_SALE);
        reqVO.setCategoryIds(categoryIds == null ? null : List.copyOf(categoryIds));
        reqVO.setSortField(ProductSpuPageReqVO.SORT_FIELD_ACTUAL_SALES_COUNT);
        reqVO.setSortAsc(false);
        return success(convertWithMerchant(spuService.getSpuPage(reqVO).getList()));
    }

    @Override
    public CommonResult<List<ProductSpuRespDTO>> getTopAvailableSpuListExcluding(
            Collection<Long> excludedSpuIds, Integer limit) {
        int size = Math.min(Math.max(limit == null ? 3 : limit, 1), 100);
        return success(convertWithMerchant(spuMapper.selectTopAvailableBySales(excludedSpuIds, size)));
    }

    @Override
    public CommonResult<List<ProductSpuRespDTO>> validateSpuList(Collection<Long> ids) {
        List<ProductSpuDO> spus = spuService.validateSpuList(ids);
        spus.forEach(spu -> spu.setGroupIds(spuService.getGroupIds(spu.getId())));
        return success(convertWithMerchant(spus));
    }

    @Override
    public CommonResult<ProductSpuRespDTO> getSpu(Long id) {
        ProductSpuDO spu = spuService.getSpu(id);
        if (spu != null) spu.setGroupIds(spuService.getGroupIds(spu.getId()));
        return success(spu == null ? null : convertWithMerchant(java.util.List.of(spu)).get(0));
    }

    private List<ProductSpuRespDTO> convertWithMerchant(List<ProductSpuDO> spus) {
        List<ProductSpuRespDTO> result = BeanUtils.toBean(spus, ProductSpuRespDTO.class);
        result.forEach(dto -> {
            if (dto.getMerchantId() != null) {
                // 交易价格快照必须能解析平台全局商家；普通租户查询会把 tenant_id=0 的商家过滤掉。
                var merchant = merchantService.getMerchantForTrade(dto.getMerchantId());
                if (merchant != null) {
                    dto.setMerchantName(merchant.getStoreName() != null ? merchant.getStoreName() : merchant.getName());
                }
            }
        });
        return result;
    }

    @Override
    public CommonResult<ProductSpuAccessRespDTO> checkAccess(Long id, Long userId, Integer count) {
        return success(spuService.checkAccess(id, userId, count));
    }

}
