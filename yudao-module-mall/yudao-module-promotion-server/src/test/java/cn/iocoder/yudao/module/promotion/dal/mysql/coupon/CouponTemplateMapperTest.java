package cn.iocoder.yudao.module.promotion.dal.mysql.coupon;

import cn.iocoder.yudao.framework.test.core.ut.BaseDbUnitTest;
import cn.iocoder.yudao.module.promotion.controller.admin.coupon.vo.template.CouponTemplatePageReqVO;
import cn.iocoder.yudao.module.promotion.dal.dataobject.coupon.CouponTemplateDO;
import cn.iocoder.yudao.module.promotion.enums.coupon.CouponTakeTypeEnum;
import cn.iocoder.yudao.module.promotion.enums.coupon.CouponTemplateValidityTypeEnum;
import jakarta.annotation.Resource;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static cn.iocoder.yudao.framework.common.enums.CommonStatusEnum.ENABLE;
import static org.junit.jupiter.api.Assertions.assertEquals;

class CouponTemplateMapperTest extends BaseDbUnitTest {

    @Resource
    private CouponTemplateMapper couponTemplateMapper;

    @Test
    void newcomerZoneReturnsRegistrationGiftsAndOrdinaryCoupons() {
        CouponTemplateDO registration = buildTemplate("registration", 2)
                .setTakeType(CouponTakeTypeEnum.REGISTER.getType()).setNewcomerOnly(false);
        CouponTemplateDO manual = buildTemplate("manual", 2)
                .setTakeType(CouponTakeTypeEnum.USER.getType()).setNewcomerOnly(true);
        CouponTemplateDO ordinary = buildTemplate("ordinary", 2)
                .setTakeType(CouponTakeTypeEnum.USER.getType()).setNewcomerOnly(false);
        couponTemplateMapper.insertBatch(List.of(registration, manual, ordinary));

        var result = couponTemplateMapper.selectPage(new CouponTemplatePageReqVO().setNewcomerZone(true));
        assertEquals(Set.of(registration.getId(), manual.getId(), ordinary.getId()), result.getList().stream()
                .map(CouponTemplateDO::getId).collect(Collectors.toSet()));
    }

    @Test
    void testSelectListByTakeType_excludesExpiredFixedDateTemplate() {
        CouponTemplateDO expiredTemplate = buildTemplate("expired", CouponTemplateValidityTypeEnum.DATE.getType())
                .setValidStartTime(LocalDateTime.now().minusDays(2))
                .setValidEndTime(LocalDateTime.now().minusDays(1));
        couponTemplateMapper.insert(expiredTemplate);
        CouponTemplateDO termTemplate = buildTemplate("term", CouponTemplateValidityTypeEnum.TERM.getType())
                .setFixedStartTerm(0)
                .setFixedEndTerm(7);
        couponTemplateMapper.insert(termTemplate);
        CouponTemplateDO futureTemplate = buildTemplate("future", CouponTemplateValidityTypeEnum.DATE.getType())
                .setValidStartTime(LocalDateTime.now().plusDays(1))
                .setValidEndTime(LocalDateTime.now().plusDays(2));
        couponTemplateMapper.insert(futureTemplate);

        List<CouponTemplateDO> templates = couponTemplateMapper.selectListByTakeType(
                CouponTakeTypeEnum.REGISTER.getType());

        assertEquals(Set.of(termTemplate.getId(), futureTemplate.getId()),
                templates.stream().map(CouponTemplateDO::getId).collect(Collectors.toSet()));
    }

    @Test
    void homeClaimLinksRequireEnabledDirectTemplatesWithStockAndValidTerm() {
        CouponTemplateDO valid = buildTemplate("valid", 2).setTakeType(CouponTakeTypeEnum.USER.getType());
        CouponTemplateDO disabled = buildTemplate("disabled", 2).setTakeType(valid.getTakeType()).setStatus(1);
        CouponTemplateDO expired = buildTemplate("expired", 1).setTakeType(valid.getTakeType())
                .setValidEndTime(LocalDateTime.now().minusDays(1));
        CouponTemplateDO exhausted = buildTemplate("exhausted", 2).setTakeType(valid.getTakeType())
                .setTotalCount(1).setTakeCount(1);
        CouponTemplateDO register = buildTemplate("register", 2);
        List<CouponTemplateDO> templates = List.of(valid, disabled, expired, exhausted, register);
        templates.forEach(couponTemplateMapper::insert);
        assertEquals(List.of(valid.getId()), couponTemplateMapper.selectDirectClaimableByIds(
                templates.stream().map(CouponTemplateDO::getId).toList())
                .stream().map(CouponTemplateDO::getId).toList());
    }

    @Test
    void selectPage_filtersByNewcomerOnlyWhenRequested() {
        CouponTemplateDO ordinary = buildTemplate("ordinary", 2).setTakeType(CouponTakeTypeEnum.USER.getType())
                .setNewcomerOnly(false);
        CouponTemplateDO newcomer = buildTemplate("newcomer", 2).setTakeType(CouponTakeTypeEnum.USER.getType())
                .setNewcomerOnly(true);
        couponTemplateMapper.insert(ordinary);
        couponTemplateMapper.insert(newcomer);

        CouponTemplatePageReqVO request = new CouponTemplatePageReqVO();
        request.setPageNo(1);
        request.setPageSize(10);
        request.setCanTakeTypes(List.of(CouponTakeTypeEnum.USER.getType()));
        request.setNewcomerOnly(true);

        assertEquals(List.of(newcomer.getId()), couponTemplateMapper.selectPage(request).getList()
                .stream().map(CouponTemplateDO::getId).toList());

        request.setNewcomerOnly(false);
        assertEquals(List.of(ordinary.getId()), couponTemplateMapper.selectPage(request).getList()
                .stream().map(CouponTemplateDO::getId).toList());
    }

    private CouponTemplateDO buildTemplate(String name, Integer validityType) {
        return new CouponTemplateDO()
                .setName(name)
                .setStatus(ENABLE.getStatus())
                .setTotalCount(CouponTemplateDO.TOTAL_COUNT_MAX)
                .setTakeLimitCount(CouponTemplateDO.TAKE_LIMIT_COUNT_MAX)
                .setTakeType(CouponTakeTypeEnum.REGISTER.getType())
                .setUsePrice(0)
                .setProductScope(1)
                .setValidityType(validityType)
                .setDiscountType(1)
                .setDiscountPrice(1000)
                .setTakeCount(0)
                .setUseCount(0);
    }

}
