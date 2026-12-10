package cn.iocoder.yudao.module.promotion.service.coupon;

import cn.iocoder.yudao.module.promotion.controller.admin.coupon.vo.CouponPromotionCreateReqVO;
import cn.iocoder.yudao.module.promotion.dal.dataobject.coupon.CouponDO;
import cn.iocoder.yudao.module.promotion.dal.dataobject.coupon.CouponPromotionDO;
import cn.iocoder.yudao.module.promotion.dal.dataobject.coupon.CouponPromotionTakeDO;
import cn.iocoder.yudao.module.promotion.dal.dataobject.coupon.CouponTemplateDO;
import cn.iocoder.yudao.module.promotion.dal.mysql.coupon.CouponMapper;
import cn.iocoder.yudao.module.promotion.dal.mysql.coupon.CouponPromotionMapper;
import cn.iocoder.yudao.module.promotion.dal.mysql.coupon.CouponPromotionTakeMapper;
import cn.iocoder.yudao.module.promotion.dal.mysql.coupon.CouponTemplateMapper;
import cn.iocoder.yudao.module.promotion.enums.coupon.CouponTakeTypeEnum;
import cn.iocoder.yudao.framework.mybatis.core.query.LambdaQueryWrapperX;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.module.promotion.enums.ErrorCodeConstants.COUPON_PROMOTION_IDEMPOTENCY_CONFLICT;
import static cn.iocoder.yudao.module.promotion.enums.ErrorCodeConstants.COUPON_PROMOTION_NOT_EXISTS;
import static cn.iocoder.yudao.module.promotion.enums.ErrorCodeConstants.COUPON_PROMOTION_TEMPLATE_CANNOT_TAKE;

@Service
public class CouponPromotionService {

    @Resource
    private CouponPromotionMapper promotionMapper;
    @Resource
    private CouponTemplateMapper templateMapper;
    @Resource
    private CouponMapper couponMapper;
    @Resource
    private CouponPromotionTakeMapper takeMapper;
    @Resource
    private CouponService couponService;

    @Transactional(rollbackFor = Exception.class)
    public CouponPromotionDO create(CouponPromotionCreateReqVO req) {
        CouponPromotionDO existing = promotionMapper.selectByIdempotencyKey(req.getIdempotencyKey());
        if (existing != null) {
            if (!Objects.equals(existing.getTemplateId(), req.getTemplateId()) || !Objects.equals(existing.getSource(), req.getSource())
                    || !Objects.equals(existing.getChannel(), req.getChannel())) {
                throw exception(COUPON_PROMOTION_IDEMPOTENCY_CONFLICT);
            }
            return existing;
        }
        CouponTemplateDO template = templateMapper.selectById(req.getTemplateId());
        if (template == null || !Integer.valueOf(0).equals(template.getStatus()) || !Objects.equals(template.getTakeType(), CouponTakeTypeEnum.USER.getType())) {
            throw exception(COUPON_PROMOTION_TEMPLATE_CANNOT_TAKE);
        }
        String code = UUID.randomUUID().toString().replace("-", "");
        CouponPromotionDO promotion = new CouponPromotionDO().setTemplateId(req.getTemplateId()).setSource(req.getSource())
                .setChannel(req.getChannel()).setShortCode(code).setIdempotencyKey(req.getIdempotencyKey())
                .setMiniProgramPath("/pages/coupon/detail?id=" + req.getTemplateId() + "&promotionCode=" + code)
                .setVisitCount(0).setTakeCount(0);
        promotionMapper.insert(promotion);
        return promotion;
    }

    public CouponPromotionDO resolve(String code) {
        return promotionMapper.selectByShortCode(code);
    }

    @Transactional(rollbackFor = Exception.class)
    public List<Long> claim(String code, Long userId) {
        CouponPromotionDO promotion = promotionMapper.selectOne(new LambdaQueryWrapperX<CouponPromotionDO>()
                .eq(CouponPromotionDO::getShortCode, code).last("FOR UPDATE"));
        if (promotion == null) {
            throw exception(COUPON_PROMOTION_NOT_EXISTS);
        }
        CouponPromotionTakeDO existing = takeMapper.selectOne(new LambdaQueryWrapperX<CouponPromotionTakeDO>()
                .eq(CouponPromotionTakeDO::getPromotionId, promotion.getId()).eq(CouponPromotionTakeDO::getUserId, userId));
        if (existing != null) {
            return Collections.singletonList(existing.getCouponId());
        }
        CouponClaimResult claim = couponService.claimUserCoupon(promotion.getTemplateId(), userId, false);
        claim.status().requireAvailable();
        Long couponId = claim.couponId();
        couponMapper.updateById(new CouponDO().setId(couponId).setPromotionId(promotion.getId()));
        takeMapper.insert(new CouponPromotionTakeDO().setPromotionId(promotion.getId()).setUserId(userId).setCouponId(couponId));
        promotion.setTakeCount(promotion.getTakeCount() + 1);
        promotionMapper.updateById(promotion);
        return List.of(couponId);
    }
}
