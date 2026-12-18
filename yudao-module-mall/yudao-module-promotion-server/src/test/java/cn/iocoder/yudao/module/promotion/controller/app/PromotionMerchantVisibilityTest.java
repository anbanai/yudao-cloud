package cn.iocoder.yudao.module.promotion.controller.app;

import cn.iocoder.yudao.framework.common.enums.CommonStatusEnum;
import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.common.pojo.PageParam;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.framework.test.core.ut.BaseMockitoUnitTest;
import cn.iocoder.yudao.module.product.api.spu.ProductSpuApi;
import cn.iocoder.yudao.module.product.api.spu.dto.ProductSpuRespDTO;
import cn.iocoder.yudao.module.promotion.controller.app.activity.AppActivityController;
import cn.iocoder.yudao.module.promotion.dal.dataobject.combination.CombinationProductDO;
import cn.iocoder.yudao.module.promotion.dal.dataobject.seckill.SeckillProductDO;
import cn.iocoder.yudao.module.promotion.controller.app.bargain.AppBargainActivityController;
import cn.iocoder.yudao.module.promotion.controller.app.combination.AppCombinationActivityController;
import cn.iocoder.yudao.module.promotion.controller.app.seckill.AppSeckillActivityController;
import cn.iocoder.yudao.module.promotion.controller.app.point.AppPointActivityController;
import cn.iocoder.yudao.module.promotion.controller.app.point.vo.AppPointActivityPageReqVO;
import cn.iocoder.yudao.module.promotion.dal.dataobject.bargain.BargainActivityDO;
import cn.iocoder.yudao.module.promotion.dal.dataobject.combination.CombinationActivityDO;
import cn.iocoder.yudao.module.promotion.dal.dataobject.point.PointActivityDO;
import cn.iocoder.yudao.module.promotion.dal.dataobject.seckill.SeckillActivityDO;
import cn.iocoder.yudao.module.promotion.service.bargain.BargainActivityService;
import cn.iocoder.yudao.module.promotion.service.bargain.BargainRecordService;
import cn.iocoder.yudao.module.promotion.service.combination.CombinationActivityService;
import cn.iocoder.yudao.module.promotion.service.seckill.SeckillActivityService;
import cn.iocoder.yudao.module.promotion.service.seckill.SeckillConfigService;
import cn.iocoder.yudao.module.promotion.service.point.PointActivityService;
import cn.iocoder.yudao.module.promotion.controller.app.seckill.vo.activity.AppSeckillActivityPageReqVO;
import cn.iocoder.yudao.module.promotion.dal.dataobject.point.PointProductDO;
import org.junit.jupiter.api.Test;
import org.mockito.InjectMocks;
import org.mockito.Mock;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PromotionMerchantVisibilityTest extends BaseMockitoUnitTest {
    @InjectMocks private AppActivityController activityController;
    @InjectMocks private AppBargainActivityController bargainController;
    @InjectMocks private AppCombinationActivityController combinationController;
    @InjectMocks private AppSeckillActivityController seckillController;
    @InjectMocks private AppPointActivityController pointController;
    @Mock private ProductSpuApi spuApi;
    @Mock private BargainActivityService bargainActivityService;
    @Mock private BargainRecordService bargainRecordService;
    @Mock private CombinationActivityService combinationActivityService;
    @Mock private SeckillActivityService seckillActivityService;
    @Mock private SeckillConfigService seckillConfigService;
    @Mock private PointActivityService pointActivityService;

    @Test
    void productOffersReportBothMinimumPricesForAvailableProductsOnly() {
        var requested = List.of(80L, 82L);
        var available = List.of(80L);
        when(spuApi.getAvailableSpuList(requested)).thenReturn(CommonResult.success(List.of(new ProductSpuRespDTO().setId(80L))));
        when(combinationActivityService.getOngoingCombinationActivities(available)).thenReturn(List.of(
                new CombinationActivityDO().setId(3L).setSpuId(80L)));
        when(combinationActivityService.getCombinationProductListByActivityIds(List.of(3L))).thenReturn(List.of(
                new CombinationProductDO().setActivityId(3L).setCombinationPrice(155),
                new CombinationProductDO().setActivityId(3L).setCombinationPrice(195)));
        when(seckillActivityService.getOngoingSeckillActivities(available)).thenReturn(List.of(
                new SeckillActivityDO().setId(3L).setSpuId(80L)));
        when(seckillActivityService.getSeckillProductListByActivityIds(List.of(3L))).thenReturn(List.of(
                new SeckillProductDO().setActivityId(3L).setSeckillPrice(120)));
        assertThat(activityController.getProductOffers(requested).getCheckedData()).containsExactlyInAnyOrder(
                new AppActivityController.ProductOffer(80L, 3L, 1, 120), new AppActivityController.ProductOffer(80L, 3L, 3, 155));
    }

    @Test
    void productOffersOmitUnavailableProducts() {
        when(spuApi.getAvailableSpuList(List.of(80L))).thenReturn(CommonResult.success(List.of()));
        assertThat(activityController.getProductOffers(List.of(80L)).getCheckedData()).isEmpty();
    }

    @Test
    void activityDetailsHideNonOperatingMerchantProducts() {
        when(spuApi.getAvailableSpuList(List.of(100L))).thenReturn(CommonResult.success(List.of()));
        when(bargainActivityService.getBargainActivity(1L)).thenReturn(new BargainActivityDO().setId(1L).setSpuId(100L));
        when(combinationActivityService.getCombinationActivity(2L)).thenReturn(new CombinationActivityDO().setId(2L).setSpuId(100L).setStatus(0));
        when(seckillActivityService.getSeckillActivity(3L)).thenReturn(new SeckillActivityDO().setId(3L).setSpuId(100L).setStatus(0));
        assertThat(bargainController.getBargainActivityDetail(1L).getCheckedData()).isNull();
        assertThat(combinationController.getCombinationActivityDetail(2L).getCheckedData()).isNull();
        assertThat(seckillController.getSeckillActivity(3L).getCheckedData()).isNull();
    }

    @Test
    void bargainListsRemoveUnavailableActivitiesInsteadOfReturningIncompleteCards() {
        var activity = new BargainActivityDO().setId(1L).setSpuId(100L);
        when(spuApi.getAvailableSpuList(List.of(100L))).thenReturn(CommonResult.success(List.of()));
        when(bargainActivityService.getBargainActivityListByCount(6)).thenReturn(List.of(activity));
        when(bargainActivityService.getBargainActivityPage(any(PageParam.class))).thenReturn(new PageResult<>(List.of(activity), 1L));
        assertThat(bargainController.getBargainActivityList(6).getCheckedData()).isEmpty();
        assertThat(bargainController.getBargainActivityPage(new PageParam()).getCheckedData().getList()).isEmpty();
    }

    @Test
    void pointCardsKeepActivityQuotaWhenProductIsSoldOut() {
        var activity = new PointActivityDO().setId(1L).setSpuId(100L).setStock(5);
        when(pointActivityService.getPointActivityPage(any())).thenReturn(new PageResult<>(List.of(activity), 1L));
        when(pointActivityService.getPointProductListByActivityIds(any())).thenReturn(new ArrayList<>(List.of(
                new PointProductDO().setActivityId(1L).setPoint(10))));
        when(spuApi.getAvailableSpuList(any())).thenReturn(CommonResult.success(List.of(
                new ProductSpuRespDTO().setId(100L).setStock(0))));

        var card = pointController.getPointActivityPage(new AppPointActivityPageReqVO()).getCheckedData().getList().get(0);

        assertThat(card.getStock()).isEqualTo(5);
        assertThat(card.getSpuStock()).isZero();
    }

    @Test
    void seckillCardsKeepActivityQuotaWhenProductIsSoldOut() {
        var activity = new SeckillActivityDO().setId(1L).setSpuId(100L).setStock(5);
        when(seckillActivityService.getSeckillActivityAppPageByConfigId(any()))
                .thenReturn(new PageResult<>(List.of(activity), 1L));
        when(seckillActivityService.getSeckillProductListByActivityIds(List.of(1L))).thenReturn(List.of(
                new SeckillProductDO().setActivityId(1L).setSeckillPrice(120)));
        when(spuApi.getAvailableSpuList(List.of(100L))).thenReturn(CommonResult.success(List.of(
                new ProductSpuRespDTO().setId(100L).setStock(0))));

        var page = seckillController.getSeckillActivityPage(new AppSeckillActivityPageReqVO()).getCheckedData();

        assertThat(page.getTotal()).isEqualTo(1L);
        var card = page.getList().get(0);
        assertThat(card.getSeckillPrice()).isEqualTo(120);
        assertThat(card.getStock()).isEqualTo(5);
        assertThat(card.getSpuStock()).isZero();
    }

    @Test
    void pointActivityPageQueriesOnlyEnabledActivities() {
        when(pointActivityService.getPointActivityPage(any())).thenReturn(PageResult.empty());

        pointController.getPointActivityPage(new AppPointActivityPageReqVO());

        verify(pointActivityService).getPointActivityPage(argThat(req -> CommonStatusEnum.isEnable(req.getStatus())));
    }

    @Test
    void pointActivityDetailsHideUnavailableSpu() {
        when(pointActivityService.getPointActivity(1L)).thenReturn(new PointActivityDO()
                .setId(1L).setSpuId(100L).setStatus(0));
        when(spuApi.getAvailableSpuList(List.of(100L))).thenReturn(CommonResult.success(List.of()));

        assertThat(pointController.getPointActivity(1L).getCheckedData()).isNull();
    }
}
