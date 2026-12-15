package cn.iocoder.yudao.module.member.service.youzan;

import cn.iocoder.yudao.framework.common.enums.CommonStatusEnum;
import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.framework.common.util.json.JsonUtils;
import cn.iocoder.yudao.framework.mybatis.core.type.EncryptTypeHandler;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.module.member.dal.dataobject.point.MemberPointRecordDO;
import cn.iocoder.yudao.module.member.dal.dataobject.user.MemberUserDO;
import cn.iocoder.yudao.module.member.dal.mysql.point.MemberPointRecordMapper;
import cn.iocoder.yudao.module.member.dal.mysql.user.MemberUserMapper;
import cn.iocoder.yudao.module.member.enums.point.MemberPointRecordStatusEnum;
import cn.iocoder.yudao.module.member.service.importing.YouzanCustomerImportRules;
import cn.iocoder.yudao.module.member.service.level.MemberLevelService;
import cn.iocoder.yudao.module.member.service.point.RecoveredPointCreditService;
import cn.iocoder.yudao.module.member.service.user.MemberMobileVerified;
import cn.iocoder.yudao.module.member.service.youzan.YouzanClaimStore.Snapshot;
import lombok.RequiredArgsConstructor;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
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
    private final YouzanMemberBindingStore bindings;
    private final RecoveredPointCreditService points;
    private final MemberLevelService levels;
    private final MemberPointRecordMapper records;

    public record Result(String status, int addedPoint, int recoveredPoint, String upgradedLevelName) { }

    @Transactional(readOnly = true)
    public boolean hasCompletedRecovery(MemberUserDO user) {
        String mobile = YouzanCustomerImportRules.normalizeMobile(user.getMobile());
        String secret = environment.getProperty("mybatis-plus.encryptor.password");
        if (mobile == null || !StringUtils.hasText(secret)) return false;
        Long tenant = TenantContextHolder.getRequiredTenantId();
        if (TenantContextHolder.isIgnore() || !tenant.equals(user.getTenantId())
                || !CommonStatusEnum.isEnable(user.getStatus())) return false;
        Long source = environment.getProperty("yudao.member.youzan.claim-source." + tenant, Long.class);
        String hash = YouzanCustomerImportRules.keyedHash(mobile, secret);
        try {
            Long bindingUser = bindings.findUser(source, hash, false);
            if (!Objects.equals(bindingUser, user.getId())) return false;
            List<Snapshot> rows = resolveSnapshots(tenant, user.getId(), mobile, hash, false);
            return !rows.isEmpty() && rows.stream().allMatch(row -> row.status() == 1);
        } catch (ServiceException conflict) {
            if (CLAIM_REVIEW_REQUIRED.getCode().equals(conflict.getCode())) return false;
            throw conflict;
        }
    }

    private List<Snapshot> resolveSnapshots(Long tenant, Long userId, String mobile, String hash, boolean lock) {
        Long source = environment.getProperty("yudao.member.youzan.claim-source." + tenant, Long.class);
        List<Snapshot> all = snapshots.findByMobile(hash, lock);
        String encryptedMobile = EncryptTypeHandler.encrypt(mobile);
        // A historical merchant row and its direct copy represent one import. Later batches are independent.
        var merchantBatches = new HashSet<Long>();
        var paidFingerprints = new HashSet<String>();
        var sourceFingerprints = new HashSet<String>();
        for (Snapshot row : all) {
            if (row.merchantId() != null) merchantBatches.add(row.batchId());
            if (row.status() == 1) paidFingerprints.add(row.fingerprint());
            if (!row.deleted() && source != null && source.equals(row.merchantId())) {
                sourceFingerprints.add(row.fingerprint());
            }
        }
        List<Snapshot> result = new ArrayList<>();
        for (Snapshot row : all) {
            boolean ownReceipt = row.status() == 1 && userId.equals(row.claimant());
            if (!ownReceipt) {
                if (row.deleted() || (row.status() == 1 && row.claimant() != null)) continue;
                if (row.merchantId() != null && !row.merchantId().equals(source)) continue;
                if (row.merchantId() == null && merchantBatches.contains(row.batchId())) continue;
            }
            if (!encryptedMobile.equals(row.encryptedMobile()) || row.points() < 0) throw exception(CLAIM_REVIEW_REQUIRED);
            MemberPointRecordDO history = records.findHistoricalRecovery(tenant, Long.toString(row.id()));
            if (row.status() == 1) {
                if (!row.dated() || !userId.equals(row.claimant()) || !matchesReceipt(history, row)) {
                    throw exception(CLAIM_REVIEW_REQUIRED);
                }
            } else if (row.status() != 0 || row.dated() || row.claimant() != null || history != null) {
                throw exception(CLAIM_REVIEW_REQUIRED);
            } else if ((paidFingerprints.contains(row.fingerprint())
                    || (row.merchantId() == null && sourceFingerprints.contains(row.fingerprint())))
                    && isLegacySnapshot(mobile, row)) {
                continue;
            }
            result.add(row);
        }
        return result;
    }

    // Before repeat imports, direct and merchant copies shared a five-field digest without the batch options.
    private boolean isLegacySnapshot(String mobile, Snapshot row) {
        String payload = JsonUtils.toJsonString(Arrays.asList(mobile, row.points(), row.growthValue(),
                row.freeLevel(), row.levelId()));
        return row.fingerprint().equals(YouzanCustomerImportRules.keyedHash(payload,
                environment.getProperty("mybatis-plus.encryptor.password")));
    }

    private static boolean matchesReceipt(MemberPointRecordDO history, Snapshot receipt) {
        if (!receipt.updatePoints() || receipt.points() == 0) return history == null;
        return history != null && receipt.claimant().equals(history.getUserId())
                && Objects.equals(receipt.points(), history.getPoint()) && Boolean.FALSE.equals(history.getDeleted())
                && MemberPointRecordStatusEnum.EFFECTIVE.getStatus().equals(history.getStatus());
    }

    // Recheck ownership after commit so a delayed event can never rebind an unlinked phone.
    @TransactionalEventListener
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public void onMobileVerified(MemberMobileVerified event) {
        if (YouzanCustomerImportRules.normalizeMobile(event.mobile()) != null) {
            recover(event.userId(), event.mobile(), false);
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public Result recover(Long userId, String verifiedMobile) {
        return recover(userId, verifiedMobile, true);
    }

    private Result recover(Long userId, String verifiedMobile, boolean allowBinding) {
        Long tenant = TenantContextHolder.getRequiredTenantId();
        String mobile = YouzanCustomerImportRules.normalizeMobile(verifiedMobile);
        String secret = environment.getProperty("mybatis-plus.encryptor.password");
        if (TenantContextHolder.isIgnore() || userId == null || mobile == null || !StringUtils.hasText(secret)) throw exception(FORBIDDEN);
        String hash = YouzanCustomerImportRules.keyedHash(mobile, secret);
        MemberUserDO user = users.selectByIdForUpdate(userId);
        if (user == null || !tenant.equals(user.getTenantId()) || !CommonStatusEnum.isEnable(user.getStatus())) throw exception(FORBIDDEN);
        if (!allowBinding && !mobile.equals(user.getMobile())) return new Result("NOT_FOUND", 0, 0, null);
        if (StringUtils.hasText(user.getMobile()) && !mobile.equals(user.getMobile())) throw exception(CLAIM_MOBILE_MISMATCH);

        List<Snapshot> rows = resolveSnapshots(tenant, userId, mobile, hash, true);
        if (rows.isEmpty()) return new Result("NOT_FOUND", 0, 0, null);
        Long source = environment.getProperty("yudao.member.youzan.claim-source." + tenant, Long.class);
        if (rows.stream().noneMatch(row -> row.status() == 0)) {
            Long bindingUser = bindings.findUser(source, hash, true);
            if (!userId.equals(bindingUser)) {
                if (!mobile.equals(user.getMobile())) return new Result("NOT_FOUND", 0, 0, null);
                bindings.bindToMatchedMember(source, hash, userId);
            }
            int recovered = rows.stream().filter(Snapshot::updatePoints).mapToInt(Snapshot::points).sum();
            String levelName = rows.stream().map(Snapshot::upgradedLevelName).filter(Objects::nonNull).findFirst().orElse(null);
            return new Result("ALREADY_RESTORED", 0, recovered, levelName);
        }

        if (!StringUtils.hasText(user.getMobile())) {
            if (users.selectByMobile(mobile) != null) throw exception(CLAIM_MOBILE_MISMATCH);
            try {
                if (users.updateById(new MemberUserDO().setId(userId).setMobile(mobile)) != 1) throw exception(FORBIDDEN);
            } catch (org.springframework.dao.DuplicateKeyException conflict) {
                throw exception(CLAIM_MOBILE_MISMATCH);
            }
        }
        int added = 0;
        int recovered = 0;
        String upgraded = null;
        for (Snapshot row : rows) {
            if (row.status() == 1) {
                if (row.updatePoints()) recovered = Math.addExact(recovered, row.points());
                if (upgraded == null) upgraded = row.upgradedLevelName();
                continue;
            }
            ApplyResult result = applySnapshot(userId, mobile, hash, row);
            added = Math.addExact(added, result.addedPoints());
            recovered = Math.addExact(recovered, result.addedPoints());
            if (result.upgradedLevelName() != null) upgraded = result.upgradedLevelName();
        }
        bindings.bindToMatchedMember(source, hash, userId);
        return new Result("RESTORED", added, recovered, upgraded);
    }

    /** Applies a direct member import to the existing member with the exact imported mobile. */
    @Transactional(rollbackFor = Exception.class)
    public BoundSnapshotResult applyImportedSnapshot(long snapshotId, String mobile) {
        Snapshot row = snapshots.findByIdForUpdate(snapshotId);
        if (row == null || row.deleted() || row.status() != 0) return BoundSnapshotResult.NOT_BOUND;
        mobile = YouzanCustomerImportRules.normalizeMobile(mobile);
        if (mobile == null) throw new IllegalStateException("导入手机号异常");

        MemberUserDO matched = users.selectByMobile(mobile);
        if (matched == null) return BoundSnapshotResult.NOT_BOUND;
        MemberUserDO user = users.selectByIdForUpdate(matched.getId());
        if (user == null || !TenantContextHolder.getRequiredTenantId().equals(user.getTenantId())
                || !CommonStatusEnum.isEnable(user.getStatus()) || !mobile.equals(user.getMobile())) {
            return BoundSnapshotResult.NOT_BOUND;
        }
        if (row.points() < 0) throw new IllegalStateException("导入积分异常");
        String secret = environment.getProperty("mybatis-plus.encryptor.password");
        String hash = YouzanCustomerImportRules.keyedHash(mobile, secret);
        applySnapshot(user.getId(), mobile, hash, row);
        Long source = row.merchantId() != null ? row.merchantId()
                : environment.getProperty("yudao.member.youzan.claim-source." + TenantContextHolder.getRequiredTenantId(), Long.class);
        bindings.bindToMatchedMember(source, hash, user.getId());
        return BoundSnapshotResult.APPLIED;
    }

    public enum BoundSnapshotResult {
        NOT_BOUND, APPLIED
    }

    private ApplyResult applySnapshot(long userId, String mobile, String hash, Snapshot row) {
        int addedPoint = row.updatePoints() && row.points() > 0 ? points.credit(userId, row.id(), row.points()) : 0;
        String upgradedLevelName = row.updateLevel() ? levels.restoreHigherLevel(userId, row.levelId()) : null;
        snapshots.markClaimed(row.id(), hash, userId, upgradedLevelName);
        return new ApplyResult(addedPoint, upgradedLevelName);
    }

    private record ApplyResult(int addedPoints, String upgradedLevelName) { }
}
