package cn.iocoder.yudao.module.product.controller.app.history;

import cn.hutool.core.collection.CollUtil;
import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.framework.common.util.object.BeanUtils;
import cn.iocoder.yudao.module.product.controller.app.history.vo.AppProductBrowseHistoryDeleteReqVO;
import cn.iocoder.yudao.module.product.controller.app.history.vo.AppProductBrowseHistoryPageReqVO;
import cn.iocoder.yudao.module.product.controller.app.history.vo.AppProductBrowseHistoryRespVO;
import cn.iocoder.yudao.module.product.controller.app.spu.vo.AppProductSpuDetailRespVO;
import cn.iocoder.yudao.module.product.dal.dataobject.history.ProductBrowseHistoryDO;
import cn.iocoder.yudao.module.product.dal.dataobject.sku.ProductSkuDO;
import cn.iocoder.yudao.module.product.dal.dataobject.spu.ProductSpuDO;
import cn.iocoder.yudao.module.product.service.history.ProductBrowseHistoryService;
import cn.iocoder.yudao.module.product.service.sku.ProductSkuService;
import cn.iocoder.yudao.module.product.service.spu.ProductSpuService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;
import static cn.iocoder.yudao.framework.common.util.collection.CollectionUtils.convertMap;
import static cn.iocoder.yudao.framework.common.util.collection.CollectionUtils.convertMultiMap;
import static cn.iocoder.yudao.framework.common.util.collection.CollectionUtils.convertSet;
import static cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils.getLoginUserId;

@Tag(name = "用户 APP - 商品浏览记录")
@RestController
@RequestMapping("/product/browse-history")
public class AppProductBrowseHistoryController {

    @Resource
    private ProductBrowseHistoryService productBrowseHistoryService;
    @Resource
    private ProductSpuService productSpuService;
    @Resource
    private ProductSkuService productSkuService;

    @DeleteMapping(value = "/delete")
    @Operation(summary = "删除商品浏览记录")
    public CommonResult<Boolean> deleteBrowseHistory(@RequestBody @Valid AppProductBrowseHistoryDeleteReqVO reqVO) {
        productBrowseHistoryService.hideUserBrowseHistory(getLoginUserId(), reqVO.getSpuIds());
        return success(Boolean.TRUE);
    }

    @DeleteMapping(value = "/clean")
    @Operation(summary = "清空商品浏览记录")
    public CommonResult<Boolean> deleteBrowseHistory() {
        productBrowseHistoryService.hideUserBrowseHistory(getLoginUserId(), null);
        return success(Boolean.TRUE);
    }

    @GetMapping(value = "/page")
    @Operation(summary = "获得商品浏览记录分页")
    public CommonResult<PageResult<AppProductBrowseHistoryRespVO>> getBrowseHistoryPage(@Valid AppProductBrowseHistoryPageReqVO reqVO) {
        Long userId = getLoginUserId();
        List<ProductBrowseHistoryDO> histories = productBrowseHistoryService.getUserHistory(userId, reqVO.getCreateTime());
        if (CollUtil.isEmpty(histories)) {
            return success(PageResult.empty());
        }

        // 每人最多 100 条足迹，先批量过滤不可见商品，再按浏览顺序分页，确保总数和页内记录一致。
        Map<Long, ProductSpuDO> spuMap = convertMap(productSpuService.getVisibleSpuList(
                convertSet(histories, ProductBrowseHistoryDO::getSpuId), userId), ProductSpuDO::getId);
        List<ProductBrowseHistoryDO> visible = histories.stream()
                .filter(history -> spuMap.containsKey(history.getSpuId())).toList();
        List<ProductBrowseHistoryDO> page = visible.stream()
                .skip((long) (reqVO.getPageNo() - 1) * reqVO.getPageSize()).limit(reqVO.getPageSize()).toList();
        if (page.isEmpty()) {
            return success(PageResult.empty((long) visible.size()));
        }

        Map<Long, List<ProductSkuDO>> skuMap = convertMultiMap(productSkuService.getAvailableSkuListBySpuId(
                convertSet(page, ProductBrowseHistoryDO::getSpuId)), ProductSkuDO::getSpuId);
        List<AppProductBrowseHistoryRespVO> list = BeanUtils.toBean(page, AppProductBrowseHistoryRespVO.class, vo -> {
            ProductSpuDO spu = spuMap.get(vo.getSpuId());
            vo.setSpuName(spu.getName()).setPicUrl(spu.getPicUrl()).setPrice(spu.getPrice())
                    .setSalesCount(spu.getSalesCount()).setStock(spu.getStock()).setSpecType(spu.getSpecType())
                    .setSkus(BeanUtils.toBean(skuMap.getOrDefault(vo.getSpuId(), List.of()), AppProductSpuDetailRespVO.Sku.class));
        });
        return success(new PageResult<>(list, (long) visible.size()));
    }

}
