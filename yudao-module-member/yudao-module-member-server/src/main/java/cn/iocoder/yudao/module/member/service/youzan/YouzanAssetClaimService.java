package cn.iocoder.yudao.module.member.service.youzan;

import cn.iocoder.yudao.framework.common.enums.CommonStatusEnum;
import cn.iocoder.yudao.framework.mybatis.core.type.EncryptTypeHandler;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.module.member.dal.dataobject.user.MemberUserDO;
import cn.iocoder.yudao.module.member.dal.mysql.user.MemberUserMapper;
import cn.iocoder.yudao.module.member.dal.mysql.point.MemberPointRecordMapper;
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

    @Transactional(rollbackFor = Exception.class)
    public Result recover(Long userId, String verifiedMobile) {
        Long tenant = TenantContextHolder.getRequiredTenantId();
        String mobile = YouzanCustomerImportRules.normalizeMobile(verifiedMobile);
        Long source = environment.getProperty("yudao.member.youzan.claim-source." + tenant, Long.class);
        String secret = environment.getProperty("mybatis-plus.encryptor.password");
        if (TenantContextHolder.isIgnore() || userId == null || mobile == null || !StringUtils.hasText(secret)) throw exception(FORBIDDEN);
        String hash = YouzanCustomerImportRules.keyedHash(mobile, secret);
        MemberUserDO user = users.selectByIdForUpdate(userId);
        if (user == null || !tenant.equals(user.getTenantId()) || !CommonStatusEnum.isEnable(user.getStatus())) throw exception(FORBIDDEN);
        if (StringUtils.hasText(user.getMobile()) && !mobile.equals(user.getMobile())) {
            throw exception(CLAIM_MOBILE_MISMATCH);
        }
        var matches = snapshots.lockByMobile(hash);
        var eligible = matches.stream().filter(snapshot -> !snapshot.deleted()
                && (snapshot.merchantId() == null || Objects.equals(source, snapshot.merchantId()) && source > 0)).toList();
        String encryptedMobile = EncryptTypeHandler.encrypt(mobile);
        Result receipt = null;
        for (var row : matches) {
            if (row.status() == 1 && row.dated() && userId.equals(row.claimant())) {
                if (!encryptedMobile.equals(row.encryptedMobile()) || receipt != null || row.points() < 0) {
                    throw exception(CLAIM_REVIEW_REQUIRED);
                }
                receipt = new Result("ALREADY_RESTORED", 0, row.points(), row.upgradedLevelName());
            }
        }
        if (eligible.isEmpty()) return receipt != null ? receipt : new Result("NOT_FOUND", 0, 0, null);

        var snapshot = eligible.get(0);
        if (eligible.stream().anyMatch(row -> !Objects.equals(row.fingerprint(), snapshot.fingerprint())
                || row.points() != snapshot.points() || !Objects.equals(row.levelId(), snapshot.levelId()))) {
            throw exception(CLAIM_REVIEW_REQUIRED);
        }
        for (var row : matches) {
            if (!encryptedMobile.equals(row.encryptedMobile())) throw exception(CLAIM_REVIEW_REQUIRED);
            if (row.status() == 1 && row.dated() && userId.equals(row.claimant())) continue;
            if (row.status() != 0 || row.dated() || row.claimant() != null || row.points() < 0) throw exception(CLAIM_REVIEW_REQUIRED);
            // Old receipts and even soft-deleted snapshots remain evidence of a prior payment.
            if (row.id() != snapshot.id() && records.findHistoricalRecovery(tenant, Long.toString(row.id())) != null) {
                throw exception(CLAIM_REVIEW_REQUIRED);
            }
        }
        if (receipt != null) return receipt;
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
