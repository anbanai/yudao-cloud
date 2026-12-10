package cn.iocoder.yudao.module.promotion.service.coupon;

import cn.iocoder.yudao.framework.common.enums.CommonStatusEnum;
import cn.iocoder.yudao.framework.common.exception.ErrorCode;
import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.module.promotion.dal.dataobject.coupon.CouponTemplateDO;
import cn.iocoder.yudao.module.promotion.enums.coupon.CouponTakeTypeEnum;
import cn.iocoder.yudao.module.promotion.enums.coupon.CouponTemplateValidityTypeEnum;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

import java.time.LocalDateTime;

import static cn.iocoder.yudao.module.promotion.enums.ErrorCodeConstants.*;

@Getter
@RequiredArgsConstructor
public enum CouponClaimStatus {
    AVAILABLE(null, null),
    LOGIN_REQUIRED("登录后可领取", COUPON_TEMPLATE_CANNOT_TAKE),
    TEMPLATE_NOT_CLAIMABLE("该优惠券暂不可领取", COUPON_TEMPLATE_CANNOT_TAKE),
    TEMPLATE_DISABLED("优惠券已停用", COUPON_TEMPLATE_CANNOT_TAKE),
    REGISTER_AUTO_ISSUE("该优惠券在注册时自动发放", COUPON_TEMPLATE_CANNOT_TAKE),
    ADMIN_ISSUE("该优惠券由商家指定发放", COUPON_TEMPLATE_CANNOT_TAKE),
    TEMPLATE_EXHAUSTED("优惠券已领完", COUPON_TEMPLATE_NOT_ENOUGH),
    TEMPLATE_EXPIRED("优惠券已过期", COUPON_TEMPLATE_EXPIRED),
    ORDER_HISTORY_EXISTS("已有历史订单", COUPON_TEMPLATE_CANNOT_TAKE),
    USER_NOT_FOUND("会员信息不存在", COUPON_TEMPLATE_CANNOT_TAKE),
    LEVEL_UPGRADED("会员等级已升级", COUPON_TEMPLATE_CANNOT_TAKE),
    ALREADY_TAKEN("已领取过新人券", COUPON_TEMPLATE_USER_ALREADY_TAKE),
    TAKE_LIMIT_REACHED("已达到领取次数上限", COUPON_TEMPLATE_USER_ALREADY_TAKE);

    private final String reason;
    private final ErrorCode error;

    public String reasonCode() {
        return this == AVAILABLE ? null : name();
    }

    public boolean showNewcomerEntry() {
        return this != LOGIN_REQUIRED && this != ORDER_HISTORY_EXISTS && this != USER_NOT_FOUND
                && this != TEMPLATE_DISABLED && this != TEMPLATE_NOT_CLAIMABLE
                && this != REGISTER_AUTO_ISSUE && this != ADMIN_ISSUE;
    }

    public void requireAvailable() {
        if (this != AVAILABLE) {
            throw new ServiceException(error.getCode(), reason);
        }
    }

    static CouponClaimStatus issuance(CouponTemplateDO template, CouponTakeTypeEnum channel) {
        if (!CommonStatusEnum.isEnable(template.getStatus())) {
            return TEMPLATE_DISABLED;
        }
        if (channel.getType().equals(template.getTakeType())) {
            return AVAILABLE;
        }
        if (channel == CouponTakeTypeEnum.USER) {
            if (CouponTakeTypeEnum.REGISTER.getType().equals(template.getTakeType())) {
                return REGISTER_AUTO_ISSUE;
            }
            if (CouponTakeTypeEnum.ADMIN.getType().equals(template.getTakeType())) {
                return ADMIN_ISSUE;
            }
        }
        return TEMPLATE_NOT_CLAIMABLE;
    }

    static CouponClaimStatus availability(CouponTemplateDO template, int quantity) {
        if (!CouponTemplateDO.TOTAL_COUNT_MAX.equals(template.getTotalCount())
                && (long) template.getTakeCount() + quantity > template.getTotalCount()) {
            return TEMPLATE_EXHAUSTED;
        }
        if (CouponTemplateValidityTypeEnum.DATE.getType().equals(template.getValidityType())
                && !template.getValidEndTime().isAfter(LocalDateTime.now())) {
            return TEMPLATE_EXPIRED;
        }
        return AVAILABLE;
    }

    static CouponClaimStatus forUser(CouponTemplateDO template, Long userId, int taken, CouponClaimStatus memberStatus) {
        CouponClaimStatus channel = issuance(template, CouponTakeTypeEnum.USER);
        if (channel != AVAILABLE) {
            return channel;
        }
        if (Boolean.TRUE.equals(template.getNewcomerOnly()) && userId != null) {
            if (memberStatus == ORDER_HISTORY_EXISTS || memberStatus == USER_NOT_FOUND) {
                return memberStatus;
            }
            // An existing holder can still use the coupon after a level upgrade or sell-out.
            if (taken > 0) {
                return ALREADY_TAKEN;
            }
            if (memberStatus != AVAILABLE) {
                return memberStatus;
            }
        }
        CouponClaimStatus stock = availability(template, 1);
        if (stock != AVAILABLE) {
            return stock;
        }
        if (userId == null) {
            return LOGIN_REQUIRED;
        }
        Integer limit = template.getTakeLimitCount();
        return limit != null && !CouponTemplateDO.TAKE_LIMIT_COUNT_MAX.equals(limit) && taken >= limit
                ? TAKE_LIMIT_REACHED : AVAILABLE;
    }
}
