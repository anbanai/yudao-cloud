package cn.iocoder.yudao.module.promotion.service.coupon;
import cn.iocoder.yudao.module.member.api.user.MemberUserApi;
import cn.iocoder.yudao.module.member.api.user.dto.MemberUserRespDTO;
import cn.iocoder.yudao.module.member.api.level.MemberLevelApi;
import cn.iocoder.yudao.module.member.api.level.dto.MemberLevelRespDTO;
import cn.iocoder.yudao.module.trade.api.order.TradeOrderApi;
import cn.iocoder.yudao.module.promotion.dal.dataobject.coupon.CouponTemplateDO;
import cn.iocoder.yudao.module.promotion.controller.app.coupon.vo.template.AppNewcomerCouponRespVO;
import cn.iocoder.yudao.framework.common.enums.CommonStatusEnum;
import cn.iocoder.yudao.framework.common.util.object.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.context.annotation.Lazy;
import jakarta.annotation.Resource;
import java.util.*;
import static java.util.Collections.singletonList;
@Service
public class CouponNewcomerService {
    @Resource private CouponTemplateService couponTemplateService;
    @Resource @Lazy private CouponService couponService;
    @Resource private MemberUserApi memberUserApi;
    @Resource private MemberLevelApi memberLevelApi;
    @Resource
    @Lazy // 订单处理和计价依赖 CouponApi，查询历史订单时再解析此依赖。
    private TradeOrderApi tradeOrderApi;

    public AppNewcomerCouponRespVO qualification(Long id, Long userId) {
        CouponTemplateDO template = couponTemplateService.getCouponTemplate(id);
        if (template == null || !CommonStatusEnum.isEnable(template.getStatus()) || !Boolean.TRUE.equals(template.getNewcomerOnly())) {
            return null;
        }
        CouponClaimStatus status = couponService.getClaimStatuses(userId, singletonList(template)).get(id);
        return toResponse(template, status).setShowEntry(userId != null && status.showNewcomerEntry());
    }

    public static AppNewcomerCouponRespVO toResponse(CouponTemplateDO template, CouponClaimStatus status) {
        return BeanUtils.toBean(template, AppNewcomerCouponRespVO.class)
                .setTemplateId(template.getId()).setShowEntry(status.showNewcomerEntry())
                .setCanTake(status == CouponClaimStatus.AVAILABLE).setReasonCode(status.reasonCode()).setReason(status.getReason());
    }

    CouponClaimStatus getMemberStatus(Long userId) {
        if (!hasNoOrders(userId)) {
            return CouponClaimStatus.ORDER_HISTORY_EXISTS;
        }
        MemberUserRespDTO user = memberUserApi.getUser(userId).getCheckedData();
        if (user == null) {
            return CouponClaimStatus.USER_NOT_FOUND;
        }
        if (user.getLevelId() != null && user.getLevelId() != 0) {
            MemberLevelRespDTO level = memberLevelApi.getMemberLevel(user.getLevelId()).getCheckedData();
            if (level == null || !Integer.valueOf(0).equals(level.getLevel())) {
                return CouponClaimStatus.LEVEL_UPGRADED;
            }
        }
        return CouponClaimStatus.AVAILABLE;
    }

    public boolean canShowVisitorEntry(Long userId) {
        MemberUserRespDTO member = memberUserApi.getUser(userId).getCheckedData();
        return member != null && Objects.equals(member.getId(), userId) && hasNoOrders(userId);
    }

    private boolean hasNoOrders(Long userId) {
        return Boolean.FALSE.equals(tradeOrderApi.hasOrderHistory(userId).getCheckedData());
    }
}
