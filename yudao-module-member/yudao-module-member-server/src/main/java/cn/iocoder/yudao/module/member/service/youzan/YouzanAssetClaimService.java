package cn.iocoder.yudao.module.member.service.youzan;

import cn.iocoder.yudao.framework.common.enums.CommonStatusEnum;
import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.framework.mybatis.core.type.EncryptTypeHandler;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.module.member.dal.dataobject.user.MemberUserDO;
import cn.iocoder.yudao.module.member.dal.mysql.user.MemberUserMapper;
import cn.iocoder.yudao.module.member.dal.mysql.point.MemberPointRecordMapper;
import cn.iocoder.yudao.module.member.dal.dataobject.point.MemberPointRecordDO;
import cn.iocoder.yudao.module.member.enums.point.MemberPointRecordStatusEnum;
import cn.iocoder.yudao.module.member.service.youzan.YouzanClaimStore.Snapshot;
import cn.iocoder.yudao.module.member.service.importing.YouzanCustomerImportRules;
import cn.iocoder.yudao.module.member.service.level.MemberLevelService;
import cn.iocoder.yudao.module.member.service.point.RecoveredPointCreditService;
import lombok.RequiredArgsConstructor;
import org.springframework.core.env.Environment;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.Objects;

import static cn.iocoder.yudao.framework.common.exception.enums.GlobalErrorCodeConstants.FORBIDDEN;
import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.module.member.enums.ErrorCodeConstants.CLAIM_MOBILE_MISMATCH;
import static cn.iocoder.yudao.module.member.enums.ErrorCodeConstants.CLAIM_REVIEW_REQUIRED;

@Service
@RequiredArgsConstructor
public class YouzanAssetClaimService {
    private final Environment environment;
    private final MemberUserMapper users;
    private final YouzanClaimStore snapshots;
    private final RecoveredPointCreditService points;
    private final MemberLevelService levels;
    private final MemberPointRecordMapper records;

    public record Result(String status, int addedPoint, int recoveredPoint, String upgradedLevelName) { }

    @Transactional(readOnly = true)
    public boolean hasCompletedRecovery(MemberUserDO user) {
        String mobile = YouzanCustomerImportRules.normalizeMobile(user.getMobile());
        String secret = environment.getProperty("mybatis-plus.encryptor.password");
        if (mobile == null || !StringUtils.hasText(secret)) {
            return false;
        }
        Long tenant = TenantContextHolder.getRequiredTenantId();
        if (TenantContextHolder.isIgnore() || !tenant.equals(user.getTenantId()) || !CommonStatusEnum.isEnable(user.getStatus())) {
            return false;
        }
        String hash = YouzanCustomerImportRules.keyedHash(mobile, secret);
        try {
            Snapshot snapshot = resolveSnapshot(tenant, user.getId(), mobile, hash, false);
            return snapshot != null && snapshot.status() == 1;
        } catch (ServiceException conflict) {
            if (CLAIM_REVIEW_REQUIRED.getCode().equals(conflict.getCode())) return false;
            throw conflict;
        }
    }

    private static boolean eligibleForSource(Snapshot row, Long source) {
        return !row.deleted() && (row.merchantId() == null || source != null && source > 0 && source.equals(row.merchantId()));
    }

    private static boolean sameAssets(Snapshot first, Snapshot second) {
        return Objects.equals(first.fingerprint(), second.fingerprint()) && first.points() == second.points()
                && Objects.equals(first.levelId(), second.levelId());
    }

    private Snapshot resolveSnapshot(Long tenant, Long userId, String mobile, String hash, boolean lock) {
        Long source = environment.getProperty("yudao.member.youzan.claim-source." + tenant, Long.class);
        var matches = snapshots.findByMobile(hash, lock);
        boolean visible = matches.stream().anyMatch(row -> eligibleForSource(row, source)
                || row.status() == 1 && row.dated() && userId.equals(row.claimant()));
        if (!visible) return null;

        String encryptedMobile = EncryptTypeHandler.encrypt(mobile);
        Snapshot receipt = null;
        Snapshot candidate = null;
        for (Snapshot row : matches) {
            if (!encryptedMobile.equals(row.encryptedMobile()) || row.points() < 0) {
                throw exception(CLAIM_REVIEW_REQUIRED);
            }
            MemberPointRecordDO history = records.findHistoricalRecovery(tenant, Long.toString(row.id()));
            if (row.status() == 1) {
                if (receipt != null || !row.dated() || !userId.equals(row.claimant())
                        || !matchesReceipt(history, row)) {
                    throw exception(CLAIM_REVIEW_REQUIRED);
                }
                receipt = row;
            } else if (row.status() != 0 || row.dated() || row.claimant() != null || history != null) {
                throw exception(CLAIM_REVIEW_REQUIRED);
            }
            if (eligibleForSource(row, source)) {
                if (candidate == null) candidate = row;
                else if (!sameAssets(candidate, row)) throw exception(CLAIM_REVIEW_REQUIRED);
            }
        }
        if (receipt != null && candidate != null && !sameAssets(receipt, candidate)) {
            throw exception(CLAIM_REVIEW_REQUIRED);
        }
        return receipt != null ? receipt : candidate;
    }

    private static boolean matchesReceipt(MemberPointRecordDO history, Snapshot receipt) {
        if (receipt.points() == 0) return history == null;
        return history != null && receipt.claimant().equals(history.getUserId())
                && Objects.equals(receipt.points(), history.getPoint()) && Boolean.FALSE.equals(history.getDeleted())
                && MemberPointRecordStatusEnum.EFFECTIVE.getStatus().equals(history.getStatus());
    }

    @Transactional(rollbackFor = Exception.class)
    public Result recover(Long userId, String verifiedMobile) {
        Long tenant = TenantContextHolder.getRequiredTenantId();
        String mobile = YouzanCustomerImportRules.normalizeMobile(verifiedMobile);
        String secret = environment.getProperty("mybatis-plus.encryptor.password");
        if (TenantContextHolder.isIgnore() || userId == null || mobile == null || !StringUtils.hasText(secret)) throw exception(FORBIDDEN);
        String hash = YouzanCustomerImportRules.keyedHash(mobile, secret);
        MemberUserDO user = users.selectByIdForUpdate(userId);
        if (user == null || !tenant.equals(user.getTenantId()) || !CommonStatusEnum.isEnable(user.getStatus())) throw exception(FORBIDDEN);
        if (StringUtils.hasText(user.getMobile()) && !mobile.equals(user.getMobile())) {
            throw exception(CLAIM_MOBILE_MISMATCH);
        }
        Snapshot snapshot = resolveSnapshot(tenant, userId, mobile, hash, true);
        if (snapshot == null) return new Result("NOT_FOUND", 0, 0, null);
        if (snapshot.status() == 1) {
            return new Result("ALREADY_RESTORED", 0, snapshot.points(), snapshot.upgradedLevelName());
        }
        int addedPoint = points.credit(userId, snapshot.id(), snapshot.points());
        if (!StringUtils.hasText(user.getMobile())) {
            if (users.selectByMobile(mobile) != null) throw exception(CLAIM_MOBILE_MISMATCH);
            try {
                if (users.updateById(new MemberUserDO().setId(userId).setMobile(mobile)) != 1) throw exception(FORBIDDEN);
            } catch (org.springframework.dao.DuplicateKeyException conflict) {
                throw exception(CLAIM_MOBILE_MISMATCH);
            }
        }
        String upgradedLevelName = levels.restoreHigherLevel(userId, snapshot.levelId());
        snapshots.markClaimed(snapshot.id(), hash, userId, upgradedLevelName);
        return new Result("RESTORED", addedPoint, addedPoint, upgradedLevelName);
    }
}
