package cn.iocoder.yudao.module.promotion.controller.app.activity;

import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.module.product.api.spu.ProductSpuApi;
import cn.iocoder.yudao.module.product.api.spu.dto.ProductSpuRespDTO;
import cn.iocoder.yudao.module.promotion.controller.app.activity.vo.AppActivityRespVO;
import cn.iocoder.yudao.module.promotion.convert.combination.CombinationActivityConvert;
import cn.iocoder.yudao.module.promotion.convert.seckill.SeckillActivityConvert;
import cn.iocoder.yudao.module.promotion.dal.dataobject.bargain.BargainActivityDO;
import cn.iocoder.yudao.module.promotion.dal.dataobject.combination.CombinationActivityDO;
import cn.iocoder.yudao.module.promotion.dal.dataobject.seckill.SeckillActivityDO;
import cn.iocoder.yudao.module.promotion.enums.common.PromotionTypeEnum;
import cn.iocoder.yudao.module.promotion.service.bargain.BargainActivityService;
import cn.iocoder.yudao.module.promotion.service.combination.CombinationActivityService;
import cn.iocoder.yudao.module.promotion.service.seckill.SeckillActivityService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.annotation.security.PermitAll;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.List;

import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;
import static cn.iocoder.yudao.framework.common.util.collection.CollectionUtils.convertList;

@Tag(name = "用户 APP - 营销活动") // 用于提供跨多个活动的 HTTP 接口
@RestController
@RequestMapping("/promotion/activity")
@Validated
public class AppActivityController {

    @Resource
    private CombinationActivityService combinationActivityService;
    @Resource
    private SeckillActivityService seckillActivityService;
    @Resource
    private BargainActivityService bargainActivityService;

    @Resource
    private ProductSpuApi productSpuApi;

    public record ProductOffer(Long spuId, Long activityId, Integer type, Integer price) {}

    @GetMapping("/product-offers")
    @Operation(summary = "批量查询可售商品的秒杀、拼团活动及最低活动价（分）")
    @PermitAll
    public CommonResult<List<ProductOffer>> getProductOffers(
            @RequestParam("spuIds") @NotEmpty @Size(max = 100) List<Long> spuIds) {
        List<ProductSpuRespDTO> products = productSpuApi.getAvailableSpuList(spuIds).getCheckedData();
        if (products.isEmpty()) {
            return success(List.of());
        }
        List<Long> availableIds = convertList(products, ProductSpuRespDTO::getId);
        List<ProductOffer> offers = new ArrayList<>();
        List<CombinationActivityDO> groups = combinationActivityService.getOngoingCombinationActivities(availableIds);
        if (!groups.isEmpty()) {
            var skus = combinationActivityService.getCombinationProductListByActivityIds(convertList(groups, CombinationActivityDO::getId));
            CombinationActivityConvert.INSTANCE.convertAppList(groups, skus, products).forEach(group -> offers.add(
                    new ProductOffer(group.getSpuId(), group.getId(), PromotionTypeEnum.COMBINATION_ACTIVITY.getType(), group.getCombinationPrice())));
        }
        List<SeckillActivityDO> sales = seckillActivityService.getOngoingSeckillActivities(availableIds);
        if (!sales.isEmpty()) {
            var skus = seckillActivityService.getSeckillProductListByActivityIds(convertList(sales, SeckillActivityDO::getId));
            SeckillActivityConvert.INSTANCE.convertAppList(sales, skus, products).forEach(sale -> offers.add(
                    new ProductOffer(sale.getSpuId(), sale.getId(), PromotionTypeEnum.SECKILL_ACTIVITY.getType(), sale.getSeckillPrice())));
        }
        return success(offers);
    }

    @GetMapping("/list-by-spu-id")
    @Operation(summary = "获得单个商品，进行中的拼团、秒杀、砍价活动信息", description = "每种活动，只返回一个")
    @Parameter(name = "spuId", description = "商品编号", required = true)
    @PermitAll
    public CommonResult<List<AppActivityRespVO>> getActivityListBySpuId(@RequestParam("spuId") Long spuId) {
        List<AppActivityRespVO> activityVOList = new ArrayList<>();
        // 1. 拼团活动
        CombinationActivityDO combinationActivity = combinationActivityService.getMatchCombinationActivityBySpuId(spuId);
        if (combinationActivity != null) {
            activityVOList.add(new AppActivityRespVO(combinationActivity.getId(), PromotionTypeEnum.COMBINATION_ACTIVITY.getType(),
                    combinationActivity.getName(), combinationActivity.getSpuId(), combinationActivity.getStartTime(), combinationActivity.getEndTime()));
        }
        // 2. 秒杀活动
        SeckillActivityDO seckillActivity = seckillActivityService.getMatchSeckillActivityBySpuId(spuId);
        if (seckillActivity != null) {
            activityVOList.add(new AppActivityRespVO(seckillActivity.getId(), PromotionTypeEnum.SECKILL_ACTIVITY.getType(),
                    seckillActivity.getName(), seckillActivity.getSpuId(), seckillActivity.getStartTime(), seckillActivity.getEndTime()));
        }
        // 3. 砍价活动
        BargainActivityDO bargainActivity = bargainActivityService.getMatchBargainActivityBySpuId(spuId);
        if (bargainActivity != null) {
            activityVOList.add(new AppActivityRespVO(bargainActivity.getId(), PromotionTypeEnum.BARGAIN_ACTIVITY.getType(),
                    bargainActivity.getName(), bargainActivity.getSpuId(), bargainActivity.getStartTime(), bargainActivity.getEndTime()));
        }
        return success(activityVOList);
    }

}
