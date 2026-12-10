package cn.iocoder.yudao.module.promotion.service.coupon;

import cn.iocoder.yudao.module.promotion.dal.dataobject.coupon.CouponTemplateDO;

/** 用户主动领取的事务结果，含发券后的下一次领取资格。 */
public record CouponClaimResult(CouponTemplateDO template, CouponClaimStatus status, Long couponId, boolean canTakeAgain) {
}
