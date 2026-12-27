package cn.iocoder.yudao.module.product.controller.app.spu;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import cn.iocoder.yudao.framework.common.enums.CommonStatusEnum;
import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.framework.common.util.object.BeanUtils;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.module.product.controller.app.spu.vo.AppProductSpuDetailRespVO;
import cn.iocoder.yudao.module.product.controller.app.spu.vo.AppProductSpuPageReqVO;
import cn.iocoder.yudao.module.product.controller.app.spu.vo.AppProductSpuRespVO;
import cn.iocoder.yudao.module.product.dal.dataobject.sku.ProductSkuDO;
import cn.iocoder.yudao.module.product.dal.dataobject.spu.ProductSpuDO;
import cn.iocoder.yudao.module.product.dal.mysql.merchant.ProductMerchantMapper;
import cn.iocoder.yudao.module.product.enums.spu.ProductSpuStatusEnum;
import cn.iocoder.yudao.module.product.service.history.ProductBrowseHistoryService;
import cn.iocoder.yudao.module.product.service.brand.ProductBrandService;
import cn.iocoder.yudao.module.product.service.sku.ProductSkuService;
import cn.iocoder.yudao.module.product.service.spu.ProductSpuService;
import cn.iocoder.yudao.module.member.api.level.MemberLevelApi;
import cn.iocoder.yudao.module.member.api.level.dto.MemberLevelRespDTO;
import cn.iocoder.yudao.module.member.api.user.MemberUserApi;
import cn.iocoder.yudao.module.member.api.user.dto.MemberUserRespDTO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.annotation.security.PermitAll;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;
import static cn.iocoder.yudao.framework.common.util.number.MoneyUtils.calculateRatePrice;
import static cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils.getLoginUserId;
import static cn.iocoder.yudao.module.product.enums.ErrorCodeConstants.SPU_NOT_ENABLE;
import static cn.iocoder.yudao.module.product.enums.ErrorCodeConstants.SPU_NOT_EXISTS;

@Tag(name = "用户 APP - 商品 SPU")
@RestController
@RequestMapping("/product/spu")
@Validated
public class AppProductSpuController {

    private static final Logger log = LoggerFactory.getLogger(AppProductSpuController.class);

    @Resource
    private ProductSpuService productSpuService;
    @Resource
    private ProductSkuService productSkuService;
    @Resource
    private ProductBrowseHistoryService productBrowseHistoryService;
    @Resource
    private ProductBrandService productBrandService;
    @Resource
    private MemberUserApi memberUserApi;
    @Resource
    private MemberLevelApi memberLevelApi;
    @Resource
    private ProductMerchantMapper productMerchantMapper;

    @GetMapping("/list-by-ids")
    @Operation(summary = "获得商品 SPU 列表")
    @Parameter(name = "ids", description = "编号列表", required = true)
    @PermitAll
    public CommonResult<List<AppProductSpuRespVO>> getSpuList(@RequestParam("ids") Set<Long> ids) {
        Long userId = getLoginUserId();
        List<ProductSpuDO> list = productSpuService.getAvailableSpuList(ids).stream()
                .filter(spu -> Boolean.TRUE.equals(productSpuService.checkAccess(spu.getId(), userId, 1).getVisible()))
                .toList();
        if (CollUtil.isNotEmpty(ids) && list.size() < ids.size()) {
            Set<Long> returnedIds = list.stream().map(ProductSpuDO::getId).collect(Collectors.toSet());
            Set<Long> missingIds = ids.stream().filter(id -> !returnedIds.contains(id)).collect(Collectors.toSet());
            log.warn("[getSpuList][商品未返回] tenantId={}, requestedCount={}, returnedCount={}, missingIds={}",
                    TenantContextHolder.getRequiredTenantId(), ids.size(), list.size(), missingIds);
        }
        if (CollUtil.isEmpty(list)) {
            return success(Collections.emptyList());
        }

        // 拼接返回
        list.forEach(spu -> spu.setSalesCount(spu.getSalesCount() + spu.getVirtualSalesCount()));
        List<AppProductSpuRespVO> voList = BeanUtils.toBean(list, AppProductSpuRespVO.class);
        fillMemberPrices(voList, getCurrentMemberLevel());
        return success(voList);
    }

    @GetMapping("/page")
    @Operation(summary = "获得商品 SPU 分页")
    @PermitAll
    public CommonResult<PageResult<AppProductSpuRespVO>> getSpuPage(@Valid AppProductSpuPageReqVO pageVO) {
        PageResult<ProductSpuDO> pageResult = productSpuService.getVisibleSpuPage(pageVO, getLoginUserId());
        if (CollUtil.isEmpty(pageResult.getList())) {
            return success(PageResult.empty(pageResult.getTotal()));
        }

        // 拼接返回
        pageResult.getList().forEach(spu -> spu.setSalesCount(spu.getSalesCount() + spu.getVirtualSalesCount()));
        PageResult<AppProductSpuRespVO> voPageResult = BeanUtils.toBean(pageResult, AppProductSpuRespVO.class);
        fillMemberPrices(voPageResult.getList(), getCurrentMemberLevel());
        return success(voPageResult);
    }

    @GetMapping("/get-detail")
    @Operation(summary = "获得商品 SPU 明细")
    @Parameter(name = "id", description = "编号", required = true)
    @PermitAll
    public CommonResult<AppProductSpuDetailRespVO> getSpuDetail(@RequestParam("id") Long id) {
        // 获得商品 SPU
        ProductSpuDO spu = productSpuService.getAvailableSpu(id);
        if (spu == null) {
            throw exception(SPU_NOT_EXISTS);
        }
        if (!ProductSpuStatusEnum.isEnable(spu.getStatus())) {
            throw exception(SPU_NOT_ENABLE, spu.getName());
        }
        if (!Boolean.TRUE.equals(productSpuService.checkAccess(id, getLoginUserId(), 1).getVisible())) {
            throw exception(SPU_NOT_ENABLE, spu.getName());
        }
        // 获得商品 SKU
        List<ProductSkuDO> skus = productSkuService.getAvailableSkuListBySpuId(spu.getId());

        // 增加浏览量
        productSpuService.updateBrowseCount(id, 1);
        // 保存浏览记录
        productBrowseHistoryService.createBrowseHistory(getLoginUserId(), id);

        // 拼接返回
        spu.setSalesCount(spu.getSalesCount() + spu.getVirtualSalesCount());
        AppProductSpuDetailRespVO spuVO = BeanUtils.toBean(spu, AppProductSpuDetailRespVO.class)
                .setSkus(BeanUtils.toBean(skus, AppProductSpuDetailRespVO.Sku.class));
        if (spu.getMerchantId() != null) {
            var merchant = productMerchantMapper.selectAvailableProfile(spu.getMerchantId());
            if (merchant != null) {
                spuVO.setMerchantName(StrUtil.blankToDefault(merchant.getStoreName(), merchant.getName()));
                spuVO.setMerchantLogoUrl(StrUtil.trimToNull(merchant.getLogoUrl()));
            }
        }
        MemberLevelRespDTO level = getCurrentMemberLevel();
        if (level != null && Boolean.TRUE.equals(spu.getMemberPriceEnabled())) {
            Map<Long, ProductSkuDO> skuMap = skus.stream().collect(Collectors.toMap(ProductSkuDO::getId, sku -> sku));
            spuVO.getSkus().forEach(sku -> {
                ProductSkuDO source = skuMap.get(sku.getId());
                Integer memberPrice = source == null || source.getPrice() == null || level.getDiscountPercent() == null
                        ? null
                        : calculateRatePrice(source.getPrice(), level.getDiscountPercent().doubleValue());
                sku.setMemberPrice(memberPrice);
                sku.setVipPrice(memberPrice);
            });
        }
        if (spu.getBrandId() != null && spu.getBrandId() > 0 && spu.getMerchantId() != null) {
            var brand = productBrandService.getBrand(spu.getBrandId());
            if (brand != null && CommonStatusEnum.isEnable(brand.getStatus()) && Boolean.TRUE.equals(brand.getShowInDetail())
                    && spu.getMerchantId().equals(brand.getMerchantId())
                    && TenantContextHolder.getRequiredTenantId().equals(brand.getTenantId())) {
                spuVO.setBrandName(brand.getName());
            }
        }
        return success(spuVO);
    }

    private MemberLevelRespDTO getCurrentMemberLevel() {
        Long userId = getLoginUserId();
        if (userId == null) return null;
        MemberUserRespDTO user = memberUserApi.getUser(userId).getCheckedData();
        if (user == null || user.getLevelId() == null || user.getLevelId() <= 0) return null;
        MemberLevelRespDTO level = memberLevelApi.getMemberLevel(user.getLevelId()).getCheckedData();
        return level == null || CommonStatusEnum.isDisable(level.getStatus()) ? null : level;
    }

    private void fillMemberPrices(List<AppProductSpuRespVO> spus, MemberLevelRespDTO level) {
        if (level == null || CollUtil.isEmpty(spus)) return;
        List<AppProductSpuRespVO> enabledSpus = spus.stream()
                .filter(spu -> Boolean.TRUE.equals(spu.getMemberPriceEnabled())).toList();
        if (CollUtil.isEmpty(enabledSpus)) return;
        Set<Long> spuIds = enabledSpus.stream().map(AppProductSpuRespVO::getId).collect(Collectors.toSet());
        Map<Long, List<ProductSkuDO>> skuMap = productSkuService.getAvailableSkuListBySpuId(spuIds).stream()
                .collect(Collectors.groupingBy(ProductSkuDO::getSpuId));
        enabledSpus.forEach(spu -> {
            Integer memberPrice = skuMap.getOrDefault(spu.getId(), Collections.emptyList()).stream()
                    .map(sku -> sku.getPrice() == null || level.getDiscountPercent() == null ? null
                            : calculateRatePrice(sku.getPrice(), level.getDiscountPercent().doubleValue()))
                    .filter(price -> price != null && price > 0)
                    .min(Integer::compareTo).orElse(null);
            spu.setMemberPrice(memberPrice);
        });
    }

}
