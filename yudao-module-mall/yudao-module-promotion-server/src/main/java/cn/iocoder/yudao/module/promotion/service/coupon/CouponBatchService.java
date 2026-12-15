package cn.iocoder.yudao.module.promotion.service.coupon;

import cn.iocoder.yudao.module.member.api.user.MemberUserApi;
import cn.iocoder.yudao.module.member.api.user.dto.MemberUserRespDTO;
import cn.iocoder.yudao.module.promotion.controller.admin.coupon.vo.CouponSendBatchReqVO;
import cn.iocoder.yudao.module.promotion.dal.dataobject.coupon.*;
import cn.iocoder.yudao.module.promotion.dal.mysql.coupon.*;
import cn.iocoder.yudao.module.promotion.enums.coupon.CouponTakeTypeEnum;
import cn.iocoder.yudao.module.promotion.enums.coupon.CouponSendBatchStatusEnum;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import jakarta.annotation.Resource;
import java.util.*;
import java.util.stream.Collectors;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/** Preview freezes the audience; only submit issues coupons. A batch is all-or-nothing. */
@Service
public class CouponBatchService {
    @Resource private CouponSendBatchMapper batchMapper;
    @Resource private CouponTemplateMapper templateMapper;
    @Resource private CouponService couponService;
    @Resource private CouponBatchSubmitService submitService;
    @Resource private MemberUserApi userApi;

    @Transactional(rollbackFor = Exception.class)
    public CouponSendBatchDO preview(CouponSendBatchReqVO req, Long operatorId) {
        String requestFingerprint = requestFingerprint(req);
        CouponSendBatchDO existing = batchMapper.selectByIdempotencyKey(req.getIdempotencyKey());
        if (existing != null) {
            require(Objects.equals(existing.getOperatorId(), operatorId)
                    && Objects.equals(existing.getTemplateId(), req.getTemplateId()), "幂等键已被其它请求使用");
            require(Objects.equals(existing.getRequestFingerprint(), requestFingerprint),
                    "幂等键已用于不同名单，请查询原发放批次");
            return existing;
        }
        CouponTemplateDO template = templateMapper.selectById(req.getTemplateId());
        require(template != null && Integer.valueOf(0).equals(template.getStatus())
                && Objects.equals(template.getTakeType(), CouponTakeTypeEnum.USER.getType()), "仅普通优惠券支持定向发放");
        Set<Long> ids = new TreeSet<>();
        List<String> failures = new ArrayList<>();
        Set<String> mobiles = new TreeSet<>();
        if (req.getUserIds() != null) {
            require(req.getUserIds().size() <= 5000, "每批最多5000人");
            List<Long> requestedIds = req.getUserIds().stream().filter(Objects::nonNull).distinct().toList();
            Set<Long> existingIds = Optional.ofNullable(userApi.getUserList(requestedIds).getCheckedData()).orElse(List.of())
                    .stream().map(MemberUserRespDTO::getId).filter(Objects::nonNull).collect(Collectors.toSet());
            for (Long id : req.getUserIds()) {
                if (id == null || !existingIds.contains(id)) { failures.add("USER_NOT_FOUND:" + id); }
                else { ids.add(id); }
            }
        }
        if (req.getMobiles() != null) {
            require(req.getMobiles().size() <= 5000, "每批最多5000手机号");
            for (String raw : req.getMobiles()) {
                String mobile = raw == null ? "" : raw.trim();
                mobiles.add(mobile);
            }
            List<String> validMobiles = mobiles.stream().filter(mobile -> mobile.matches("^1[3-9][0-9]{9}$")).toList();
            Map<String, Long> userIdsByMobile = Optional.ofNullable(userApi.getUserListByMobiles(validMobiles).getCheckedData())
                    .orElse(List.of()).stream().filter(user -> user.getMobile() != null && user.getId() != null)
                    .collect(Collectors.toMap(MemberUserRespDTO::getMobile, MemberUserRespDTO::getId, (first, ignored) -> first));
            for (String mobile : mobiles) {
                if (!mobile.matches("^1[3-9][0-9]{9}$")) { failures.add("INVALID_MOBILE:" + mobile); continue; }
                Long userId = userIdsByMobile.get(mobile);
                if (userId == null) { failures.add("MOBILE_NOT_FOUND:" + mobile); } else { ids.add(userId); }
            }
        }
        if (req.getTagIds() != null && !req.getTagIds().isEmpty()) {
            require(req.getTagIds().size() <= 100, "标签过多");
            List<MemberUserRespDTO> users = Optional.ofNullable(userApi.getUserListByTags(req.getTagIds()).getCheckedData()).orElse(List.of());
            for (MemberUserRespDTO user : users) { if (user.getId() != null) { ids.add(user.getId()); } }
        }
        require(ids.size() <= 5000, "每批最多5000人，请缩小圈选范围");
        if (Integer.valueOf(1).equals(template.getValidityType()) && template.getValidEndTime().isBefore(java.time.LocalDateTime.now())) {
            failures.add("TEMPLATE_EXPIRED");
        }
        if (template.getTakeLimitCount() != -1) {
            Map<Long, Integer> takeCounts = couponService.getTakeCountMapByTemplateIdAndUserIds(template.getId(), ids);
            for (Long id : ids) {
                if (takeCounts.getOrDefault(id, 0) >= template.getTakeLimitCount()) {
                    failures.add("TAKE_LIMIT_REACHED:" + id);
                }
            }
        }
        if (template.getTotalCount() != -1 && (long) template.getTakeCount() + ids.size() > template.getTotalCount()) { failures.add("TEMPLATE_NOT_ENOUGH"); }
        CouponSendBatchDO batch = new CouponSendBatchDO().setTemplateId(req.getTemplateId())
                .setOperatorId(operatorId).setStatus(0).setIdempotencyKey(req.getIdempotencyKey())
                .setRequestFingerprint(requestFingerprint).setTotalCount(ids.size()).setSuccessCount(0).setFailureCount(failures.size())
                .setMobileSnapshot(String.join(",", mobiles))
                .setUserSnapshot(ids.stream().map(String::valueOf).collect(Collectors.joining(",")))
                .setFailureDetails(String.join("\n", failures)).setTemplateSnapshot(snapshot(template));
        batchMapper.insert(batch);
        return batch;
    }

    public CouponSendBatchDO submit(Long id, Long operatorId) {
        try {
            return submitService.submit(id, operatorId);
        } catch (RuntimeException exception) {
            CouponSendBatchDO batch = batchMapper.selectById(id);
            require(batch != null && Objects.equals(batch.getOperatorId(), operatorId), "发放批次不存在");
            if (Integer.valueOf(CouponSendBatchStatusEnum.PENDING.getStatus()).equals(batch.getStatus())) {
                batchMapper.markFailedIfPending(id, operatorId,
                        Math.max(1, batch.getFailureCount() == null ? 0 : batch.getFailureCount()),
                        exception.getMessage() == null ? "发放失败" : exception.getMessage());
                return batchMapper.selectById(id);
            }
            if (Integer.valueOf(CouponSendBatchStatusEnum.FAILED.getStatus()).equals(batch.getStatus())) {
                return batch;
            }
            throw exception;
        }
    }

    private String snapshot(CouponTemplateDO template) {
        return cn.hutool.json.JSONUtil.toJsonStr(cn.iocoder.yudao.framework.common.util.object.BeanUtils.toBean(template,
                cn.iocoder.yudao.module.promotion.controller.admin.coupon.vo.template.CouponTemplateBaseVO.class));
    }

    public CouponSendBatchDO get(Long id, Long operatorId) {
        CouponSendBatchDO batch = batchMapper.selectById(id);
        require(batch != null && Objects.equals(batch.getOperatorId(), operatorId), "发放批次不存在");
        return batch;
    }

    private String requestFingerprint(CouponSendBatchReqVO req) {
        List<Long> userIds = req.getUserIds() == null ? List.of() : req.getUserIds().stream()
                .distinct().sorted(Comparator.nullsFirst(Long::compareTo)).toList();
        List<String> mobiles = req.getMobiles() == null ? List.of() : req.getMobiles().stream()
                .map(mobile -> mobile == null ? "" : mobile.trim()).distinct().sorted().toList();
        List<Long> tagIds = req.getTagIds() == null ? List.of() : req.getTagIds().stream()
                .distinct().sorted(Comparator.nullsFirst(Long::compareTo)).toList();
        String canonicalRequest = cn.hutool.json.JSONUtil.toJsonStr(Arrays.asList(req.getTemplateId(), userIds, mobiles, tagIds));
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(canonicalRequest.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("无法校验发放名单", exception);
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) { throw new IllegalArgumentException(message); }
    }
}
