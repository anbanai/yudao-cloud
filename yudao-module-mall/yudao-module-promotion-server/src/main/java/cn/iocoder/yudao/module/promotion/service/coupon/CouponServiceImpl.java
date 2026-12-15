package cn.iocoder.yudao.module.promotion.service.coupon;

import cn.hutool.core.collection.CollStreamUtil;
import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.map.MapUtil;
import cn.hutool.core.util.ObjUtil;
import cn.hutool.core.util.ObjectUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.extra.spring.SpringUtil;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.framework.mybatis.core.query.LambdaQueryWrapperX;
import cn.iocoder.yudao.framework.common.util.date.LocalDateTimeUtils;
import cn.iocoder.yudao.module.member.api.user.MemberUserApi;
import cn.iocoder.yudao.module.member.api.user.dto.MemberUserRespDTO;
import cn.iocoder.yudao.module.promotion.controller.admin.coupon.vo.coupon.CouponPageReqVO;
import cn.iocoder.yudao.module.promotion.convert.coupon.CouponConvert;
import cn.iocoder.yudao.module.promotion.dal.dataobject.coupon.CouponDO;
import cn.iocoder.yudao.module.promotion.dal.dataobject.coupon.CouponTemplateDO;
import cn.iocoder.yudao.module.promotion.dal.mysql.coupon.CouponMapper;
import cn.iocoder.yudao.module.promotion.dal.mysql.coupon.CouponTemplateMapper;
import cn.iocoder.yudao.module.promotion.enums.coupon.CouponIssueTypeEnum;
import cn.iocoder.yudao.module.promotion.enums.coupon.CouponStatusEnum;
import cn.iocoder.yudao.module.promotion.enums.coupon.CouponTakeTypeEnum;
import cn.iocoder.yudao.module.promotion.enums.coupon.CouponTypeEnum;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.framework.common.util.collection.CollectionUtils.*;
import static cn.iocoder.yudao.framework.common.util.collection.MapUtils.findAndThen;
import static cn.iocoder.yudao.module.promotion.enums.ErrorCodeConstants.*;
import static java.util.Arrays.asList;

/**
 * 优惠劵 Service 实现类
 *
 * @author 芋道源码
 */
@Slf4j
@Service
@Validated
public class CouponServiceImpl implements CouponService {

    @Resource
    private CouponTemplateService couponTemplateService;
    @Resource
    private CouponNewcomerService newcomerService;

    @Resource
    private CouponTemplateMapper couponTemplateMapper;

    @Resource
    private CouponMapper couponMapper;

    @Resource
    private MemberUserApi memberUserApi;

    @Resource private cn.iocoder.yudao.module.promotion.dal.mysql.coupon.CouponExchangeRecordMapper exchangeMapper;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void useCoupons(List<Long> ids, Long userId, Long orderId) {
        for (Long id : new TreeSet<>(ids)) { useCoupon(id, userId, orderId); }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void returnCoupons(List<Long> ids, Long orderId) {
        for (Long id : new TreeSet<>(ids)) {
            CouponDO coupon = couponMapper.selectOne(new cn.iocoder.yudao.framework.mybatis.core.query.LambdaQueryWrapperX<CouponDO>()
                .eq(CouponDO::getId, id).last("FOR UPDATE"));
            if (coupon == null) { throw exception(COUPON_NOT_EXISTS); }
            // Reject an old cancel callback after a returned coupon was used on another order.
            if (Objects.equals(coupon.getUseOrderId(), orderId)) { returnUsedCoupon(id); }
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void fulfillExchange(Long orderId) {
        exchangeMapper.update(null, new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<cn.iocoder.yudao.module.promotion.dal.dataobject.coupon.CouponExchangeRecordDO>()
                .eq(cn.iocoder.yudao.module.promotion.dal.dataobject.coupon.CouponExchangeRecordDO::getOrderId, orderId)
                .eq(cn.iocoder.yudao.module.promotion.dal.dataobject.coupon.CouponExchangeRecordDO::getStatus, 0)
                .set(cn.iocoder.yudao.module.promotion.dal.dataobject.coupon.CouponExchangeRecordDO::getStatus, 1)
                .set(cn.iocoder.yudao.module.promotion.dal.dataobject.coupon.CouponExchangeRecordDO::getFulfilledTime, LocalDateTime.now()));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void useCoupon(Long id, Long userId, Long orderId) {
        // 校验状态
        CouponDO coupon = couponMapper.selectOne(new cn.iocoder.yudao.framework.mybatis.core.query.LambdaQueryWrapperX<CouponDO>()
                .eq(CouponDO::getId, id).eq(CouponDO::getUserId, userId).last("FOR UPDATE"));
        if (coupon == null) {
            throw exception(COUPON_NOT_EXISTS);
        }
        if (Objects.equals(coupon.getStatus(), CouponStatusEnum.USED.getStatus()) && Objects.equals(coupon.getUseOrderId(), orderId)) { return; }
        if (ObjectUtil.notEqual(coupon.getStatus(), CouponStatusEnum.UNUSED.getStatus())) {
            throw exception(COUPON_STATUS_NOT_UNUSED);
        }
        // 校验有效期；为避免定时器没跑，实际优惠劵已经过期
        if (!LocalDateTimeUtils.isBetween(coupon.getValidStartTime(), coupon.getValidEndTime())) {
            throw exception(COUPON_VALID_TIME_NOT_NOW);
        }

        // 更新状态
        int updateCount = couponMapper.updateByIdAndStatus(id, CouponStatusEnum.UNUSED.getStatus(),
                new CouponDO().setStatus(CouponStatusEnum.USED.getStatus())
                        .setUseOrderId(orderId).setUseTime(LocalDateTime.now()));
        if (updateCount == 0) {
            throw exception(COUPON_STATUS_NOT_UNUSED);
        }
        if (Integer.valueOf(2).equals(coupon.getCouponType())) {
            exchangeMapper.insert(new cn.iocoder.yudao.module.promotion.dal.dataobject.coupon.CouponExchangeRecordDO()
                    .setCouponId(id).setUserId(userId).setSpuId(coupon.getExchangeSpuId()).setSkuId(coupon.getExchangeSkuId())
                    .setStatus(0).setOrderId(orderId).setIdempotencyKey(orderId + ":" + id));
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void returnUsedCoupon(Long id) {
        // 校验存在
        CouponDO coupon = couponMapper.selectOne(new cn.iocoder.yudao.framework.mybatis.core.query.LambdaQueryWrapperX<CouponDO>()
                .eq(CouponDO::getId, id).last("FOR UPDATE"));
        if (coupon == null) {
            throw exception(COUPON_NOT_EXISTS);
        }
        // Duplicate refund callbacks are no-ops after the first return.
        if (ObjectUtil.notEqual(coupon.getStatus(), CouponStatusEnum.USED.getStatus())) { return; }

        // 退还
        Integer status = LocalDateTimeUtils.beforeNow(coupon.getValidEndTime())
                ? CouponStatusEnum.EXPIRE.getStatus() // 退还时可能已经过期了
                : CouponStatusEnum.UNUSED.getStatus();
        int updateCount = couponMapper.updateByIdAndStatus(id, CouponStatusEnum.USED.getStatus(),
                new CouponDO().setStatus(status));
        if (updateCount == 0) {
            throw exception(COUPON_STATUS_NOT_USED);
        }

        exchangeMapper.update(null, new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<cn.iocoder.yudao.module.promotion.dal.dataobject.coupon.CouponExchangeRecordDO>()
                .eq(cn.iocoder.yudao.module.promotion.dal.dataobject.coupon.CouponExchangeRecordDO::getCouponId, id)
                .eq(cn.iocoder.yudao.module.promotion.dal.dataobject.coupon.CouponExchangeRecordDO::getOrderId, coupon.getUseOrderId())
                .ne(cn.iocoder.yudao.module.promotion.dal.dataobject.coupon.CouponExchangeRecordDO::getStatus, 2)
                .set(cn.iocoder.yudao.module.promotion.dal.dataobject.coupon.CouponExchangeRecordDO::getStatus, 2)
                .set(cn.iocoder.yudao.module.promotion.dal.dataobject.coupon.CouponExchangeRecordDO::getCancelTime, LocalDateTime.now()));
    }

    @Override
    @Transactional
    public void deleteCoupon(Long id) {
        // 校验存在
        CouponDO coupon = validateCouponExists(id);

        // 更新优惠劵
        int deleteCount = couponMapper.delete(id,
                asList(CouponStatusEnum.UNUSED.getStatus(), CouponStatusEnum.EXPIRE.getStatus()));
        if (deleteCount == 0) {
            throw exception(COUPON_DELETE_FAIL_USED);
        }

        // 减少优惠劵模板的领取数量 -1
        couponTemplateService.updateCouponTemplateTakeCount(coupon.getTemplateId(), -1);
    }

    private CouponTemplateDO lockTemplate(Long templateId) {
        return couponTemplateMapper.selectOne(new LambdaQueryWrapperX<CouponTemplateDO>()
                .eq(CouponTemplateDO::getId, templateId).last("FOR UPDATE"));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public CouponClaimResult claimUserCoupon(Long templateId, Long userId, boolean requireNewcomerTemplate) {
        CouponTemplateDO template = lockTemplate(templateId);
        if (requireNewcomerTemplate && (template == null || !Boolean.TRUE.equals(template.getNewcomerOnly()))) {
            return new CouponClaimResult(template, CouponClaimStatus.TEMPLATE_NOT_CLAIMABLE, null, false);
        }
        if (template == null) {
            throw exception(COUPON_TEMPLATE_NOT_EXISTS);
        }
        return claimLockedTemplate(template, userId);
    }

    private CouponClaimResult claimLockedTemplate(CouponTemplateDO template, Long userId) {
        CouponClaimStatus member = memberStatus(template, userId);
        int taken = 0;
        if (userId != null && needsTakeCount(template)) {
            // Use a current read even if an outer promotion transaction already established a snapshot.
            taken = couponMapper.selectList(new LambdaQueryWrapperX<CouponDO>().select(CouponDO::getId)
                    .eq(CouponDO::getTemplateId, template.getId()).eq(CouponDO::getUserId, userId)
                    .last("FOR UPDATE")).size();
        }
        CouponClaimStatus status = CouponClaimStatus.forUser(template, userId, taken, member);
        if (status != CouponClaimStatus.AVAILABLE) {
            return new CouponClaimResult(template, status, null, false);
        }
        Long couponId = issueCoupons(template, Set.of(userId), CouponIssueTypeEnum.USER).get(userId).get(0);
        template.setTakeCount(template.getTakeCount() + 1);
        boolean canTakeAgain = CouponClaimStatus.forUser(template, userId, taken + 1, member) == CouponClaimStatus.AVAILABLE;
        return new CouponClaimResult(template, status, couponId, canTakeAgain);
    }

    private Map<Long, List<Long>> issueCoupons(CouponTemplateDO template, Set<Long> userIds, CouponIssueTypeEnum issueType) {
        couponTemplateService.updateCouponTemplateTakeCount(template.getId(), userIds.size());

        // 3. 批量保存优惠劵
        List<CouponDO> couponList = convertList(userIds, userId -> CouponConvert.INSTANCE.convert(template, userId, issueType));
        couponMapper.insertBatch(couponList);

        // 4. 增加优惠劵模板的领取数量
        return convertMultiMap(couponList, CouponDO::getUserId, CouponDO::getId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<Long, List<Long>> takeCouponByAdmin(Long templateId, Set<Long> userIds) {
        return issueToUsers(templateId, userIds, CouponIssueTypeEnum.ADMIN, CouponTakeTypeEnum.USER);
    }

    private Map<Long, List<Long>> issueToUsers(Long templateId, Set<Long> userIds, CouponIssueTypeEnum issueType,
                                              CouponTakeTypeEnum templateType) {
        CouponTemplateDO template = lockTemplate(templateId);
        if (template == null) {
            throw exception(COUPON_TEMPLATE_NOT_EXISTS);
        }
        CouponClaimStatus.issuance(template, templateType).requireAvailable();
        Set<Long> recipients = new HashSet<>(userIds);
        if (!recipients.isEmpty()) {
            removeTakeLimitUser(recipients, template);
        }
        if (recipients.isEmpty()) {
            throw exception(COUPON_TEMPLATE_USER_ALREADY_TAKE);
        }
        CouponClaimStatus.availability(template, recipients.size()).requireAvailable();
        return issueCoupons(template, recipients, issueType);
    }

    @Override
    public List<Long> takeCouponsByAdmin(Map<Long, Integer> giveCoupons, Long userId) {
        if (CollUtil.isEmpty(giveCoupons)) {
            return Collections.emptyList();
        }

        List<Long> couponIds = new ArrayList<>();
        // 循环发放
        for (Map.Entry<Long, Integer> entry : giveCoupons.entrySet()) {
            try {
                for (int i = 0; i < entry.getValue(); i++) {
                    Map<Long, List<Long>> userCouponIdsMap = getSelf().takeCouponByAdmin(
                            entry.getKey(), CollUtil.newHashSet(userId));
                    findAndThen(userCouponIdsMap, userId, couponIds::addAll);
                }
            } catch (Exception e) {
                log.error("[takeCouponsByAdmin][coupon({}) 优惠券发放失败 userId({})]", entry, userId, e);
            }
        }
        return couponIds;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Long takeCouponForBenefit(Long templateId, Long userId, String bizId) {
        if (templateId == null || userId == null || StrUtil.isBlank(bizId)) {
            throw new IllegalArgumentException("权益发券参数不能为空");
        }
        if (bizId.length() > 64) {
            throw new IllegalArgumentException("权益发券业务单号过长");
        }
        MemberUserRespDTO user = memberUserApi.getUser(userId).getCheckedData();
        if (user == null || user.getId() == null) {
            throw new IllegalArgumentException("会员用户不存在");
        }
        // CouponTemplateService is tenant-aware; loading the template here also
        // prevents a caller from issuing a coupon from another tenant.
        CouponTemplateDO template = couponTemplateService.getCouponTemplate(templateId);
        if (template == null) {
            throw exception(COUPON_TEMPLATE_NOT_EXISTS);
        }
        CouponDO existing = couponMapper.selectOne(new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<CouponDO>()
                .eq(CouponDO::getSourceBizId, bizId));
        if (existing != null) {
            if (!Objects.equals(existing.getUserId(), userId) || !Objects.equals(existing.getTemplateId(), templateId)) {
                throw new IllegalStateException("权益发券业务单号已被使用");
            }
            return existing.getId();
        }
        List<Long> ids = getSelf().takeCouponByAdmin(templateId, CollUtil.newHashSet(userId)).get(userId);
        if (ids == null || ids.size() != 1) {
            throw new IllegalStateException("权益优惠券发放失败");
        }
        CouponDO coupon = new CouponDO();
        coupon.setId(ids.get(0));
        coupon.setSourceBizId(bizId);
        couponMapper.updateById(coupon);
        return ids.get(0);
    }

    @Override
    public void invalidateCouponsByAdmin(List<Long> giveCouponIds, Long userId) {
        // 循环收回
        for (Long couponId : giveCouponIds) {
            // couponId 为空或 0 则跳过
            if (null == couponId || couponId <= 0) {
                continue;
            }
            try {
                getSelf().invalidateCoupon(couponId, userId);
            } catch (Exception e) {
                log.error("[invalidateCouponsByAdmin][couponId({}) 收回优惠券失败]", couponId, e);
            }
        }
    }

    /**
     * 【管理员】收回优惠券
     *
     * @param couponId 模版编号
     * @param userId   用户编号
     */
    @Transactional(rollbackFor = Exception.class, propagation = Propagation.REQUIRES_NEW) // 每次调用开启一个新的事务，避免在一个大的事务里面
    public void invalidateCoupon(Long couponId, Long userId) {
        if (couponId == null || couponId <= 0) {
            return;
        }
        // 1.1 校验优惠券
        CouponDO coupon = couponMapper.selectByIdAndUserId(couponId, userId);
        if (coupon == null) {
            throw exception(COUPON_NOT_EXISTS);
        }
        // 1.2 校验模板
        CouponTemplateDO couponTemplate = couponTemplateService.getCouponTemplate(coupon.getTemplateId());
        if (couponTemplate == null) {
            throw exception(COUPON_TEMPLATE_NOT_EXISTS);
        }
        // 1.3 校验优惠券是否已经使用，如若使用则先不管
        if (ObjUtil.equal(coupon.getStatus(), CouponStatusEnum.USED.getStatus())) {
            log.info("[invalidateCoupon][coupon({}) 已经使用，无法作废]", couponId);
            return;
        }

        int deleted = couponMapper.delete(couponId, asList(CouponStatusEnum.UNUSED.getStatus(), CouponStatusEnum.EXPIRE.getStatus()));
        if (deleted > 0) { couponTemplateService.updateCouponTemplateTakeCount(couponTemplate.getId(), -1); }
    }

    @Override
    public void takeCouponByRegister(Long userId) {
        List<CouponTemplateDO> templates = couponTemplateService.getCouponTemplateListByTakeType(CouponTakeTypeEnum.REGISTER);
        for (CouponTemplateDO template : templates) {
            try {
                getSelf().takeCouponByRegisterTemplate(template.getId(), userId);
            } catch (Exception e) {
                log.error("[takeCouponByRegister][templateId({}) 给用户({})发放新人券失败]", template.getId(), userId, e);
            }
        }
    }

    @Transactional(rollbackFor = Exception.class, propagation = Propagation.REQUIRES_NEW)
    public void takeCouponByRegisterTemplate(Long templateId, Long userId) {
        issueToUsers(templateId, Set.of(userId), CouponIssueTypeEnum.REGISTER, CouponTakeTypeEnum.REGISTER);
    }

    @Override
    public int expireCoupon() {
        // 1. 查询待过期的优惠券
        List<CouponDO> list = couponMapper.selectListByStatusAndValidEndTimeLe(
                CouponStatusEnum.UNUSED.getStatus(), LocalDateTime.now());
        if (CollUtil.isEmpty(list)) {
            return 0;
        }

        // 2. 遍历执行
        int count = 0;
        for (CouponDO coupon : list) {
            try {
                boolean success = expireCoupon(coupon);
                if (success) {
                    count++;
                }
            } catch (Exception e) {
                log.error("[expireCoupon][coupon({}) 更新为已过期失败]", coupon.getId(), e);
            }
        }
        return count;
    }

    /**
     * 过期单个优惠劵
     *
     * @param coupon 优惠劵
     * @return 是否过期成功
     */
    private boolean expireCoupon(CouponDO coupon) {
        // 更新记录状态
        int updateRows = couponMapper.updateByIdAndStatus(coupon.getId(), CouponStatusEnum.UNUSED.getStatus(),
                new CouponDO().setStatus(CouponStatusEnum.EXPIRE.getStatus()));
        if (updateRows == 0) {
            log.error("[expireCoupon][coupon({}) 更新为已过期失败]", coupon.getId());
            return false;
        }
        log.info("[expireCoupon][coupon({}) 更新为已过期成功]", coupon.getId());
        return true;
    }

    /**
     * 过滤掉达到领取上线的用户
     *
     * @param userIds        用户编号数组
     * @param couponTemplate 优惠劵模版
     */
    private void removeTakeLimitUser(Set<Long> userIds, CouponTemplateDO couponTemplate) {
        if (couponTemplateService.isTakeLimitCountUnlimited(couponTemplate.getTakeLimitCount())) {
            return;
        }
        // 查询已领过券的用户
        List<CouponDO> alreadyTakeCoupons = couponMapper.selectList(new LambdaQueryWrapperX<CouponDO>()
                .select(CouponDO::getUserId)
                .eq(CouponDO::getTemplateId, couponTemplate.getId())
                .in(CouponDO::getUserId, userIds)
                .last("FOR UPDATE"));
        if (CollUtil.isEmpty(alreadyTakeCoupons)) {
            return;
        }
        // 移除达到领取限制的用户
        Map<Long, Integer> userTakeCountMap = CollStreamUtil.groupBy(alreadyTakeCoupons, CouponDO::getUserId, Collectors.summingInt(c -> 1));
        userIds.removeIf(userId -> MapUtil.getInt(userTakeCountMap, userId, 0) >= couponTemplate.getTakeLimitCount());
    }

    //======================= 查询相关 =======================

    @Override
    public Long getUnusedCouponCount(Long userId) {
        return couponMapper.selectCountByUserIdAndStatus(userId, CouponStatusEnum.UNUSED.getStatus());
    }

    @Override
    public PageResult<CouponDO> getCouponPage(CouponPageReqVO pageReqVO) {
        // 获得用户编号
        if (StrUtil.isNotEmpty(pageReqVO.getNickname())) {
            List<MemberUserRespDTO> users = memberUserApi.getUserListByNickname(pageReqVO.getNickname()).getCheckedData();
            if (CollUtil.isEmpty(users)) {
                return PageResult.empty();
            }
            pageReqVO.setUserIds(convertSet(users, MemberUserRespDTO::getId));
        }
        // 分页查询
        PageResult<CouponDO> page = couponMapper.selectPage(pageReqVO);
        applyCurrentStackingRules(page.getList());
        return page;
    }

    @Override
    public List<CouponDO> getCouponList(Long userId, Integer status) {
        List<CouponDO> coupons = couponMapper.selectListByUserIdAndStatus(userId, status);
        applyCurrentStackingRules(coupons);
        return coupons;
    }

    private void applyCurrentStackingRules(List<CouponDO> coupons) {
        List<CouponDO> unused = filterList(coupons, coupon -> CouponStatusEnum.UNUSED.getStatus().equals(coupon.getStatus()));
        if (unused.isEmpty()) {
            return;
        }
        Map<Long, CouponTemplateDO> templates = convertMap(
                couponTemplateMapper.selectByIds(convertSet(unused, CouponDO::getTemplateId)), CouponTemplateDO::getId);
        for (CouponDO coupon : unused) {
            CouponTemplateDO template = templates.get(coupon.getTemplateId());
            if (template != null) {
                coupon.setStackWithPromotion(template.getStackWithPromotion()).setCanStack(template.getCanStack());
            }
            if (CouponTypeEnum.isExchange(coupon.getCouponType())) {
                coupon.setStackWithPromotion(true);
            }
            boolean canStack = Boolean.TRUE.equals(coupon.getCanStack())
                    && CouponTypeEnum.supportsStacking(coupon.getCouponType(), coupon.getDiscountType());
            coupon.setCanStack(canStack).setStackLimit(canStack ? CouponTypeEnum.MAX_STACK_COUNT : 1);
        }
    }

    @Override
    public Map<Long, Integer> getTakeCountMapByTemplateIds(Collection<Long> templateIds, Long userId) {
        if (CollUtil.isEmpty(templateIds)) {
            return Collections.emptyMap();
        }
        return couponMapper.selectCountByUserIdAndTemplateIdIn(userId, templateIds);
    }

    @Override
    public Map<Long, Integer> getTakeCountMapByTemplateIdAndUserIds(Long templateId, Collection<Long> userIds) {
        if (CollUtil.isEmpty(userIds)) {
            return Collections.emptyMap();
        }
        return couponMapper.selectCountByTemplateIdAndUserIds(templateId, userIds);
    }

    @Override
    public Map<Long, CouponClaimStatus> getClaimStatuses(Long userId, List<CouponTemplateDO> templates) {
        Set<Long> limited = convertSet(templates, CouponTemplateDO::getId, this::needsTakeCount);
        Map<Long, Integer> counts = userId == null ? Map.of() : getTakeCountMapByTemplateIds(limited, userId);
        CouponClaimStatus member = CouponClaimStatus.AVAILABLE;
        if (userId != null && templates.stream().anyMatch(this::requiresNewcomerCheck)) {
            member = newcomerService.getMemberStatus(userId);
        }
        Map<Long, CouponClaimStatus> statuses = new HashMap<>();
        for (CouponTemplateDO template : templates) {
            statuses.put(template.getId(), CouponClaimStatus.forUser(template, userId,
                    counts.getOrDefault(template.getId(), 0), member));
        }
        return statuses;
    }

    private boolean needsTakeCount(CouponTemplateDO template) {
        return Boolean.TRUE.equals(template.getNewcomerOnly())
                || !CouponTemplateDO.TAKE_LIMIT_COUNT_MAX.equals(template.getTakeLimitCount());
    }

    private boolean requiresNewcomerCheck(CouponTemplateDO template) {
        return Boolean.TRUE.equals(template.getNewcomerOnly())
                && CouponClaimStatus.issuance(template, CouponTakeTypeEnum.USER) == CouponClaimStatus.AVAILABLE;
    }

    private CouponClaimStatus memberStatus(CouponTemplateDO template, Long userId) {
        return userId != null && requiresNewcomerCheck(template)
                ? newcomerService.getMemberStatus(userId) : CouponClaimStatus.AVAILABLE;
    }

    @Override
    public CouponDO getCoupon(Long userId, Long id) {
        CouponDO coupon = couponMapper.selectByIdAndUserId(id, userId);
        if (coupon != null) {
            applyCurrentStackingRules(List.of(coupon));
        }
        return coupon;
    }

    @Override
    public CouponDO getCoupon(Long id) {
        return couponMapper.selectById(id);
    }

    private CouponDO validateCouponExists(Long id) {
        CouponDO coupon = couponMapper.selectOne(new cn.iocoder.yudao.framework.mybatis.core.query.LambdaQueryWrapperX<CouponDO>()
                .eq(CouponDO::getId, id).last("FOR UPDATE"));
        if (coupon == null) {
            throw exception(COUPON_NOT_EXISTS);
        }
        return coupon;
    }

    /**
     * 获得自身的代理对象，解决 AOP 生效问题
     *
     * @return 自己
     */
    private CouponServiceImpl getSelf() {
        return SpringUtil.getBean(getClass());
    }

}
