package cn.iocoder.yudao.module.member.service.importing;

import cn.iocoder.yudao.framework.common.enums.CommonStatusEnum;
import cn.iocoder.yudao.framework.common.util.json.JsonUtils;
import cn.iocoder.yudao.module.member.controller.admin.user.vo.MemberUserUpdateLevelReqVO;
import cn.iocoder.yudao.module.member.dal.dataobject.importing.MemberYouzanImportBatchDO;
import cn.iocoder.yudao.module.member.dal.dataobject.importing.MemberYouzanPointSnapshotDO;
import cn.iocoder.yudao.module.member.dal.dataobject.user.MemberUserDO;
import cn.iocoder.yudao.module.member.dal.mysql.importing.MemberYouzanImportBatchMapper;
import cn.iocoder.yudao.module.member.dal.mysql.importing.MemberYouzanPointSnapshotMapper;
import cn.iocoder.yudao.module.member.enums.point.MemberPointBizTypeEnum;
import cn.iocoder.yudao.module.member.service.level.MemberLevelService;
import cn.iocoder.yudao.module.member.service.point.MemberPointRecordService;
import cn.iocoder.yudao.module.member.service.user.MemberUserService;
import cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils;
import com.fasterxml.jackson.core.type.TypeReference;
import jakarta.annotation.Resource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.module.member.dal.mysql.level.MemberLevelMapper;
import cn.iocoder.yudao.module.member.dal.dataobject.level.MemberLevelDO;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;

import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.invalidParamException;

@Service
public class MemberYouzanImportService {

    private static final com.fasterxml.jackson.databind.ObjectMapper PAYLOAD_JSON = new com.fasterxml.jackson.databind.ObjectMapper();

    private static final int STATUS_PREVIEW = 0;
    private static final int STATUS_IMPORTED = 1;
    private static final int STATUS_EXPIRED = 2;
    private static final int MAX_ROWS = 10_000;

    @Resource
    private MemberYouzanImportBatchMapper batchMapper;
    @Resource
    private MemberYouzanPointSnapshotMapper snapshotMapper;
    @Resource
    private MemberLevelMapper levelMapper;
    @Resource
    private MemberUserService memberUserService;
    @Resource
    private MemberPointRecordService pointRecordService;
    @Resource
    private MemberLevelService levelService;
    @Resource
    private JdbcTemplate jdbc;
    @Resource
    private Environment environment;
    @Value("${mybatis-plus.encryptor.password}")
    private String hashSecret;

    public List<String> listAuthorizedMerchantIds() {
        return jdbc.queryForList("""
                SELECT merchant_id FROM member_youzan_import_grant
                WHERE tenant_id = ? AND operator_id = ?
                ORDER BY merchant_id
                """, Long.class, TenantContextHolder.getRequiredTenantId(), SecurityFrameworkUtils.getLoginUserId())
                .stream().map(String::valueOf).toList();
    }

    private void requireGrant(Long merchantId, boolean lock) {
        if (merchantId == null || jdbc.queryForList("SELECT operator_id FROM member_youzan_import_grant WHERE tenant_id=? AND merchant_id=? AND operator_id=?" + (lock ? " FOR UPDATE" : ""), Long.class, TenantContextHolder.getRequiredTenantId(), merchantId, SecurityFrameworkUtils.getLoginUserId()).isEmpty()) {
            throw new AccessDeniedException("无此商家的导入授权");
        }
    }

    private Map<String, Long> enabledLevels(boolean lock) {
        var levels = levelMapper.selectList(new LambdaQueryWrapper<MemberLevelDO>().eq(MemberLevelDO::getStatus, 0).orderByAsc(MemberLevelDO::getId).last(lock, "FOR UPDATE"));
        Map<String, Long> byName = new HashMap<>();
        for (MemberLevelDO level : levels) {
            String name = level.getName();
            // A duplicate name in historical data cannot identify a unique level.
            byName.put(name, byName.containsKey(name) ? null : level.getId());
        }
        return byName;
    }

    public PreviewResult preview(MultipartFile file, Long merchantId) throws IOException {
        return preview(file, merchantId, true, true);
    }

    public PreviewResult preview(MultipartFile file, Long merchantId, boolean updatePoints, boolean updateLevel) throws IOException {
        if (!updatePoints && !updateLevel) throw invalidParamException("至少选择积分或等级一项");
        if (merchantId != null) {
            requireGrant(merchantId, false);
        }
        if (file == null || file.isEmpty()) {
            throw invalidParamException("请上传客户模板");
        }
        List<Map<Integer, String>> sourceRows;
        try {
            sourceRows = YouzanMemberWorkbook.read(file, updatePoints, updateLevel);
        } catch (IllegalArgumentException ex) {
            throw invalidParamException("{}", ex.getMessage());
        }
        if (sourceRows.size() - 1 > MAX_ROWS) {
            throw invalidParamException("单次最多导入 10000 行");
        }

        List<SnapshotPayload> payload = new ArrayList<>();
        List<PreviewRow> resultRows = new ArrayList<>();
        Map<String, Long> levels = enabledLevels(false);
        Set<String> conflicts = YouzanCustomerImportRules.conflictingMobiles(sourceRows.stream().skip(1)
                .filter(row -> !isBlank(row)).map(row -> new YouzanCustomerImportRules.SourceAsset(
                        YouzanCustomerImportRules.normalizeMobile(get(row, 2)),
                        updatePoints ? YouzanCustomerImportRules.parseLegacyPoints(get(row, 11)) : null,
                        updateLevel ? get(row, 7) : null, updateLevel ? get(row, 8) : null)).toList());
        Map<String, String> firstAssetsByMobile = new HashMap<>();
        int validCount = 0;
        int invalidCount = 0;
        for (int index = 1; index < sourceRows.size(); index++) {
            Map<Integer, String> row = sourceRows.get(index);
            if (isBlank(row)) continue;
            String mobile = get(row, 2);
            String points = get(row, 11);
            Integer legacyPoints = updatePoints ? YouzanCustomerImportRules.parseLegacyPoints(points) : Integer.valueOf(0);
            String error = YouzanCustomerImportRules.normalizeMobile(mobile) == null ? "手机号缺失或格式无效" : null;
            if (error == null && updatePoints && legacyPoints == null) error = "客户积分必须为非负整数";
            String level = updateLevel ? get(row, 8) : null;
            Long mappedLevelId = level == null || level.isBlank() ? null : levels.get(level);
            if (error == null && conflicts.contains(YouzanCustomerImportRules.normalizeMobile(mobile))) error = "同一手机号的资产记录冲突，整组跳过";
            if (error == null && updateLevel && level != null && !level.isBlank() && mappedLevelId == null) error = "免费等级未匹配到唯一的启用等级";
            if (error == null && updateLevel && get(row, 7) != null && !get(row, 7).isBlank()
                    && parseNonNegativeInteger(get(row, 7)) == null) error = "成长值必须为非负整数";

            String selectedAssets = JsonUtils.toJsonString(java.util.Arrays.asList(
                    updatePoints ? legacyPoints : null, updateLevel ? get(row, 7) : null,
                    updateLevel ? level : null, updateLevel ? mappedLevelId : null));
            String mobileKey = YouzanCustomerImportRules.normalizeMobile(mobile);
            String previousAssets = mobileKey == null ? null : firstAssetsByMobile.putIfAbsent(mobileKey, selectedAssets);
            if (error == null && previousAssets != null) {
                error = previousAssets.equals(selectedAssets) ? "同批次重复手机号，已跳过" : "同一手机号对应不同资产，整组跳过";
            }
            boolean accepted = error == null;
            String outcome = accepted ? "确认后按手机号匹配会员" : error;
            if (accepted) {
                validCount++;
                SnapshotPayload item = new SnapshotPayload();
                item.setMobile(mobileKey);
                item.setPoints(legacyPoints);
                item.setGrowthValue(updateLevel ? parseNonNegativeInteger(get(row, 7)) : null);
                item.setFreeLevel(level);
                item.setMappedLevelId(mappedLevelId);
                item.setUpdatePoints(updatePoints);
                item.setUpdateLevel(updateLevel);
                item.setRowNumber(index + 1);
                payload.add(item);
            } else {
                invalidCount++;
            }
            resultRows.add(new PreviewRow(index + 1, YouzanCustomerImportRules.maskMobile(mobile),
                    updatePoints ? legacyPoints : null, updateLevel && mappedLevelId != null ? level : null, outcome));
        }

        if (resultRows.isEmpty()) throw invalidParamException("客户模板没有数据行");
        MemberYouzanImportBatchDO batch = new MemberYouzanImportBatchDO();
        batch.setOperatorId(SecurityFrameworkUtils.getLoginUserId());
        batch.setTenantId(TenantContextHolder.getRequiredTenantId());
        batch.setMaskedRows(JsonUtils.toJsonString(resultRows));
        batch.setMerchantId(merchantId);
        batch.setUpdatePoints(updatePoints);
        batch.setUpdateLevel(updateLevel);
        batch.setStatus(STATUS_PREVIEW);
        batch.setTotalRows(validCount + invalidCount);
        batch.setValidRows(validCount);
        batch.setInvalidRows(invalidCount);
        batch.setExpiresAt(LocalDateTime.now().plusMinutes(30));
        batch.setEncryptedPayload(JsonUtils.toJsonString(payload));
        batchMapper.insert(batch);
        return new PreviewResult(batch.getId(), batch.getExpiresAt(), validCount, invalidCount, updatePoints, updateLevel, resultRows);
    }

    @Transactional(rollbackFor = Exception.class)
    public ImportResult confirm(Long batchId) {
        MemberYouzanImportBatchDO batch = batchMapper.selectByIdForUpdate(batchId);
        validateOwner(batch);
        if (batch.getMerchantId() != null) {
            requireGrant(batch.getMerchantId(), true);
        }
        if (batch.getStatus() == STATUS_IMPORTED) {
            return toImportResult(batch);
        }
        if (batch.getStatus() != STATUS_PREVIEW) {
            throw new IllegalStateException("预览状态已失效，请重新上传");
        }
        if (batch.getExpiresAt() == null || !batch.getExpiresAt().isAfter(LocalDateTime.now())) {
            batch.setStatus(STATUS_EXPIRED);
            batchMapper.updateById(batch);
            throw new IllegalStateException("预览已过期，请重新上传");
        }

        return importSnapshots(batch);
    }

    private ImportResult importSnapshots(MemberYouzanImportBatchDO batch) {
        Map<Integer, String> outcomes = new HashMap<>();
        List<SnapshotPayload> payload;
        try {
            payload = PAYLOAD_JSON.readValue(batch.getEncryptedPayload(), new TypeReference<>() { });
        } catch (IOException | IllegalArgumentException ex) {
            throw new IllegalStateException("批次数据无效，请重新预览");
        }
        int imported = 0;
        int skipped = 0;
        int changed = 0;
        var levels = enabledLevels(true);
        for (SnapshotPayload item : payload) {
            // Batch options are the authoritative, immutable confirmation choice.
            boolean batchUpdatesPoints = Boolean.TRUE.equals(batch.getUpdatePoints());
            boolean batchUpdatesLevel = Boolean.TRUE.equals(batch.getUpdateLevel());
            boolean payloadUpdatesPoints = Boolean.TRUE.equals(item.getUpdatePoints());
            boolean payloadUpdatesLevel = Boolean.TRUE.equals(item.getUpdateLevel());
            if (payloadUpdatesPoints != batchUpdatesPoints || payloadUpdatesLevel != batchUpdatesLevel) {
                throw new IllegalStateException("批次资产选择与预览数据不一致，请重新预览");
            }
            item.setUpdatePoints(batchUpdatesPoints);
            item.setUpdateLevel(batchUpdatesLevel);
            String mobileHash = YouzanCustomerImportRules.keyedHash(item.getMobile(), hashSecret);
            String snapshotHash = fingerprint(item);
            MemberYouzanPointSnapshotDO existing = snapshotMapper.findBatchSnapshot(batch.getId(), batch.getMerchantId(), mobileHash, true);
            MemberYouzanPointSnapshotDO historical = existing == null
                    ? snapshotMapper.findSource(batch.getMerchantId(), mobileHash, true) : null;
            if (item.getMappedLevelId() != null
                    && !Objects.equals(levels.get(item.getFreeLevel()), item.getMappedLevelId())) {
                throw new IllegalStateException("预览后数据已变化，请重新预览");
            }
            if (existing != null || historical != null) {
                MemberYouzanPointSnapshotDO processed = existing != null ? existing : historical;
                boolean different = !snapshotHash.equals(processed.getSnapshotHash());
                if (different) {
                    changed++;
                }
                outcomes.put(item.getRowNumber(), different ? "历史快照已处理，跳过" : "重复快照，跳过");
                skipped++;
                continue;
            }
            MemberUserDO matchedUser = memberUserService.getUserByMobile(item.getMobile());
            if (matchedUser == null) {
                outcomes.put(item.getRowNumber(), "未匹配到现有会员，跳过");
                skipped++;
                continue;
            }
            MemberUserDO lockedUser = memberUserService.getUserForUpdate(matchedUser.getId());
            if (lockedUser == null || !Objects.equals(lockedUser.getTenantId(), batch.getTenantId())
                    || !Objects.equals(lockedUser.getMobile(), item.getMobile())) {
                outcomes.put(item.getRowNumber(), "会员手机号已变化，跳过");
                skipped++;
                continue;
            }
            if (!CommonStatusEnum.isEnable(lockedUser.getStatus())) {
                outcomes.put(item.getRowNumber(), "会员账号已停用，跳过");
                skipped++;
                continue;
            }
            // Serialize imports for the same member, then recheck the historical source. A
            // different batch can have completed while this batch waited for the member lock.
            historical = snapshotMapper.findSource(batch.getMerchantId(), mobileHash, true);
            if (historical != null) {
                boolean different = !snapshotHash.equals(historical.getSnapshotHash());
                if (different) changed++;
                outcomes.put(item.getRowNumber(), different ? "历史快照已处理，跳过" : "重复快照，跳过");
                skipped++;
                continue;
            }
            MemberYouzanPointSnapshotDO snapshot = new MemberYouzanPointSnapshotDO();
            snapshot.setBatchId(batch.getId());
            snapshot.setTenantId(batch.getTenantId());
            snapshot.setMerchantId(batch.getMerchantId());
            snapshot.setMappedLevelId(item.getMappedLevelId());
            snapshot.setMobileHash(mobileHash);
            snapshot.setEncryptedMobile(item.getMobile());
            snapshot.setLegacyPoints(item.getPoints());
            snapshot.setGrowthValue(item.getGrowthValue());
            snapshot.setFreeLevel(item.getFreeLevel());
            snapshot.setSnapshotHash(snapshotHash);
            snapshot.setUpdatePoints(item.getUpdatePoints() == null || item.getUpdatePoints());
            snapshot.setUpdateLevel(item.getUpdateLevel() == null || item.getUpdateLevel());
            snapshotMapper.insert(snapshot);
            applyMatchedAssets(lockedUser, snapshot);
            outcomes.put(item.getRowNumber(), "已导入现有会员");
            imported++;
        }
        batch.setExpiresAt(null);
        List<PreviewRow> rows = maskedRows(batch).stream()
                .map(row -> new PreviewRow(row.rowNumber(), row.maskedMobile(), row.legacyPoints(), row.levelName(),
                        outcomes.getOrDefault(row.rowNumber(), row.outcome()))).toList();
        batch.setMaskedRows(JsonUtils.toJsonString(rows));
        batch.setStatus(STATUS_IMPORTED);
        batch.setImportedRows(imported);
        batch.setSkippedRows(skipped);
        batch.setChangedRows(changed);
        batch.setEncryptedPayload(null);
        batchMapper.updateById(batch);
        return toImportResult(batch);
    }

    private void applyMatchedAssets(MemberUserDO user, MemberYouzanPointSnapshotDO snapshot) {
        if (Boolean.TRUE.equals(snapshot.getUpdatePoints()) && snapshot.getLegacyPoints() != null
                && snapshot.getLegacyPoints() > 0) {
            Math.addExact(Objects.requireNonNullElse(user.getPoint(), 0), snapshot.getLegacyPoints());
            pointRecordService.createPointRecord(user.getId(), snapshot.getLegacyPoints(),
                    MemberPointBizTypeEnum.YOUZAN_IMPORT, String.valueOf(snapshot.getId()));
        }
        if (!Boolean.TRUE.equals(snapshot.getUpdateLevel()) || snapshot.getMappedLevelId() == null) {
            return;
        }
        MemberLevelDO importedLevel = levelMapper.selectById(snapshot.getMappedLevelId());
        MemberLevelDO currentLevel = levelMapper.selectById(user.getLevelId());
        if (importedLevel == null || !CommonStatusEnum.isEnable(importedLevel.getStatus())) {
            throw new IllegalStateException("导入等级已失效，请重新预览");
        }
        if (currentLevel != null && currentLevel.getLevel() != null && importedLevel.getLevel() != null
                && currentLevel.getLevel() >= importedLevel.getLevel()) {
            return;
        }
        levelService.updateUserLevel(new MemberUserUpdateLevelReqVO().setId(user.getId())
                .setLevelId(importedLevel.getId()).setReason("有赞会员导入"));
    }

    public ImportResult getResult(Long batchId) {
        MemberYouzanImportBatchDO batch = batchMapper.selectResult(batchId);
        validateOwner(batch);
        if (batch.getMerchantId() != null) {
            requireGrant(batch.getMerchantId(), false);
        }
        return toImportResult(batch);
    }

    private String fingerprint(SnapshotPayload item) {
        return YouzanCustomerImportRules.keyedHash(JsonUtils.toJsonString(java.util.Arrays.asList(item.getMobile(), item.getPoints(), item.getGrowthValue(), item.getFreeLevel(), item.getMappedLevelId(), item.getUpdatePoints(), item.getUpdateLevel())), hashSecret);
    }

    private void validateOwner(MemberYouzanImportBatchDO batch) {
        if (batch == null || !Objects.equals(TenantContextHolder.getRequiredTenantId(), batch.getTenantId()) || !Objects.equals(SecurityFrameworkUtils.getLoginUserId(), batch.getOperatorId())) {
            throw new AccessDeniedException("导入批次不可访问");
        }
    }

    private ImportResult toImportResult(MemberYouzanImportBatchDO batch) {
        return new ImportResult(batch.getId(), batch.getStatus(), batch.getTotalRows(), batch.getValidRows(),
                batch.getInvalidRows(), batch.getImportedRows(), batch.getSkippedRows(), batch.getChangedRows(),
                batch.getUpdatePoints(), batch.getUpdateLevel(), batch.getExpiresAt(), maskedRows(batch),
                batch.getMerchantId() == null ? null : batch.getMerchantId().toString());
    }

    private List<PreviewRow> maskedRows(MemberYouzanImportBatchDO batch) {
        return JsonUtils.parseObject(batch.getMaskedRows(), new TypeReference<List<PreviewRow>>() { });
    }

    private boolean isBlank(Map<Integer, String> row) {
        return row == null || row.values().stream().allMatch(value -> value == null || value.isBlank());
    }

    private String get(Map<Integer, String> row, int index) {
        String value = row.get(index);
        return value == null ? null : value.trim();
    }

    private Integer parseNonNegativeInteger(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            int parsed = Integer.parseInt(value.trim());
            return parsed < 0 ? null : parsed;
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    @lombok.Data
    public static class SnapshotPayload {
        private String mobile;
        private Integer points;
        private Integer growthValue;
        private String freeLevel;
        private Long mappedLevelId;
        private Integer rowNumber;
        private Boolean updatePoints;
        private Boolean updateLevel;
    }

    public record PreviewRow(int rowNumber, String maskedMobile, Integer legacyPoints, String levelName, String outcome) { }
    public record PreviewResult(Long batchId, LocalDateTime expiresAt, int validCount, int invalidCount,
                                boolean updatePoints, boolean updateLevel, List<PreviewRow> rows) { }
    public record ImportResult(Long batchId, Integer status, Integer totalRows, Integer validRows,
                               Integer invalidRows, Integer importedRows, Integer skippedRows, Integer changedRows,
                               Boolean updatePoints, Boolean updateLevel, LocalDateTime expiresAt, List<PreviewRow> rows, String merchantId) { }
}
