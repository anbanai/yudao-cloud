package cn.iocoder.yudao.module.member.service.importing;

import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.module.member.dal.dataobject.importing.MemberYouzanImportBatchDO;
import cn.iocoder.yudao.module.member.dal.dataobject.importing.MemberYouzanPointSnapshotDO;
import cn.iocoder.yudao.module.member.dal.dataobject.level.MemberLevelDO;
import cn.iocoder.yudao.module.member.dal.dataobject.user.MemberUserDO;
import cn.iocoder.yudao.module.member.dal.mysql.importing.MemberYouzanImportBatchMapper;
import cn.iocoder.yudao.module.member.dal.mysql.importing.MemberYouzanPointSnapshotMapper;
import cn.iocoder.yudao.module.member.dal.mysql.level.MemberLevelMapper;
import cn.iocoder.yudao.module.member.service.level.MemberLevelService;
import cn.iocoder.yudao.module.member.service.point.MemberPointRecordService;
import cn.iocoder.yudao.module.member.service.user.MemberUserService;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class MemberYouzanImportServiceTest {

    private MemberUserDO member(String mobile) {
        MemberUserDO member = new MemberUserDO().setId(7L).setMobile(mobile).setStatus(0).setPoint(10);
        member.setTenantId(1L);
        return member;
    }

    @Test
    void listsOnlyTheCurrentOperatorsAuthorizedSourceIdsAsStrings() {
        var dataSource = new org.springframework.jdbc.datasource.DriverManagerDataSource(
                "jdbc:h2:mem:" + java.util.UUID.randomUUID() + ";DB_CLOSE_DELAY=-1", "sa", "");
        var jdbc = new JdbcTemplate(dataSource);
        jdbc.execute("CREATE TABLE member_youzan_import_grant (tenant_id BIGINT, merchant_id BIGINT, operator_id BIGINT)");
        jdbc.update("INSERT INTO member_youzan_import_grant VALUES (1,9,2),(1,9007199254740993,2),(1,10,3),(2,11,2)");
        var service = new MemberYouzanImportService();
        ReflectionTestUtils.setField(service, "jdbc", jdbc);
        TenantContextHolder.setTenantId(1L);
        try (var security = mockStatic(SecurityFrameworkUtils.class)) {
            security.when(SecurityFrameworkUtils::getLoginUserId).thenReturn(2L);
            assertEquals(List.of("9", "9007199254740993"), service.listAuthorizedMerchantIds());
            security.when(SecurityFrameworkUtils::getLoginUserId).thenReturn(4L);
            assertEquals(List.of(), service.listAuthorizedMerchantIds());
        } finally {
            TenantContextHolder.clear();
        }
    }

    private MockMultipartFile csv(boolean wrongHeader) {
        var columns = new ArrayList<>(YouzanCustomerImportRules.HEADERS);
        if (wrongHeader) columns.set(2, "无效表头");
        var lines = new ArrayList<String>();
        lines.add(String.join(",", columns));
        String[] suffixes = {"01", "01", "02", "02", "03", ""};
        String[] points = {"7", "7", "8", "8", "-1", "0"};
        for (int index = 0; index < points.length; index++) {
            var row = new ArrayList<>(Collections.nCopies(40, ""));
            row.set(2, suffixes[index].isEmpty() ? "" : "138000000" + suffixes[index]);
            row.set(7, index == 3 ? "2" : "1");
            if (index < 4) row.set(8, "合成等级1");
            if (index == 4) row.set(8, "未配置等级");
            row.set(11, points[index]);
            lines.add(String.join(",", row));
        }
        return new MockMultipartFile("file", "synthetic.csv", "text/csv",
                ("\uFEFF" + String.join("\r\n", lines) + "\r\n").getBytes(StandardCharsets.UTF_8));
    }


    @Test
    void selectionIsSavedWithPreviewAndUnselectedAssetIsNotValidated() throws Exception {
        var batches = mock(MemberYouzanImportBatchMapper.class);
        var snapshots = mock(MemberYouzanPointSnapshotMapper.class);
        var levels = mock(MemberLevelMapper.class);
        var jdbc = mock(JdbcTemplate.class);
        var service = new MemberYouzanImportService();
        ReflectionTestUtils.setField(service, "batchMapper", batches);
        ReflectionTestUtils.setField(service, "snapshotMapper", snapshots);
        ReflectionTestUtils.setField(service, "levelMapper", levels);
        ReflectionTestUtils.setField(service, "jdbc", jdbc);
        ReflectionTestUtils.setField(service, "hashSecret", "synthetic-only");
        var memberUsers = mock(MemberUserService.class);
        var pointRecords = mock(MemberPointRecordService.class);
        var memberLevels = mock(MemberLevelService.class);
        when(memberUsers.getUserByMobile(anyString())).thenAnswer(call -> member((String) call.getArgument(0)));
        when(memberUsers.getUserForUpdate(7L)).thenAnswer(call -> member("13800000001"));
        ReflectionTestUtils.setField(service, "memberUserService", memberUsers);
        ReflectionTestUtils.setField(service, "pointRecordService", pointRecords);
        ReflectionTestUtils.setField(service, "levelService", memberLevels);
        var saved = new AtomicReference<MemberYouzanImportBatchDO>();
        when(batches.insert(any(MemberYouzanImportBatchDO.class))).thenAnswer(call -> {
            MemberYouzanImportBatchDO batch = call.getArgument(0);
            batch.setId(21L); saved.set(batch); return 1;
        });
        when(snapshots.insert(any(MemberYouzanPointSnapshotDO.class))).thenAnswer(call -> {
            ((MemberYouzanPointSnapshotDO) call.getArgument(0)).setId(301L);
            return 1;
        });
        when(levels.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of(
                MemberLevelDO.builder().id(1L).name("合成等级1").status(0).level(1).build()));
        when(levels.selectById(1L)).thenReturn(MemberLevelDO.builder().id(1L).name("合成等级1")
                .status(0).level(1).build());
        TenantContextHolder.setTenantId(1L);
        when(jdbc.queryForList(anyString(), eq(Long.class), eq(1L), eq(9L), eq(2L))).thenReturn(List.of(2L));
        var levelRow = new ArrayList<>(Collections.nCopies(YouzanCustomerImportRules.HEADERS.size(), ""));
        levelRow.set(2, "13800000001");
        levelRow.set(8, "合成等级1");
        var csv = new MockMultipartFile("file", "level-only.csv", "text/csv",
                ("\uFEFF" + String.join(",", YouzanCustomerImportRules.HEADERS) + "\r\n"
                        + String.join(",", levelRow) + "\r\n").getBytes(StandardCharsets.UTF_8));
        try (var security = mockStatic(SecurityFrameworkUtils.class)) {
            security.when(SecurityFrameworkUtils::getLoginUserId).thenReturn(2L);
            var preview = service.preview(csv, 9L, false, true);
            assertEquals(1, preview.validCount());
            assertFalse(preview.updatePoints());
            assertTrue(preview.updateLevel());
            assertFalse(saved.get().getUpdatePoints());
            assertTrue(saved.get().getUpdateLevel());
            assertFalse(service.preview(csv, 9L, false, true).rows().get(0).outcome().contains("积分"));
            assertThrows(ServiceException.class, () -> service.preview(csv, 9L, false, false));
            var pointsOnly = new MockMultipartFile("file", "points.csv", "text/csv",
                    "客户积分,客户手机号\n35,13800000001".getBytes(StandardCharsets.UTF_8));
            var row = service.preview(pointsOnly, 9L, true, false).rows().get(0);
            assertEquals(35, row.legacyPoints());
            assertEquals("138****0001", row.maskedMobile());
            assertEquals(2, row.rowNumber());
            when(batches.selectByIdForUpdate(21L)).thenAnswer(call -> saved.get());
            assertEquals(1, service.confirm(21L).importedRows());
            var snapshot = ArgumentCaptor.forClass(MemberYouzanPointSnapshotDO.class);
            verify(snapshots).insert(snapshot.capture());
            assertEquals(35, snapshot.getValue().getLegacyPoints());
            assertEquals("13800000001", snapshot.getValue().getEncryptedMobile());
            assertNull(snapshot.getValue().getRestoreStatus()); // Leave the legacy column at its database default.
            assertFalse(snapshot.getValue().getUpdateLevel());
            assertNull(snapshot.getValue().getMappedLevelId());
            verify(pointRecords).createPointRecord(7L, 35,
                    cn.iocoder.yudao.module.member.enums.point.MemberPointBizTypeEnum.YOUZAN_IMPORT, "301");
        } finally {
            TenantContextHolder.clear();
        }
    }

    @Test
    void sixRowsRejectConflictsAndBindTheConfirmation() throws Exception {
        var batches = mock(MemberYouzanImportBatchMapper.class);
        var snapshots = mock(MemberYouzanPointSnapshotMapper.class);
        var levels = mock(MemberLevelMapper.class);
        var jdbc = mock(JdbcTemplate.class);
        var service = new MemberYouzanImportService();
        ReflectionTestUtils.setField(service, "batchMapper", batches);
        ReflectionTestUtils.setField(service, "snapshotMapper", snapshots);
        ReflectionTestUtils.setField(service, "levelMapper", levels);
        ReflectionTestUtils.setField(service, "jdbc", jdbc);
        ReflectionTestUtils.setField(service, "hashSecret", "synthetic-only");
        var memberUsers = mock(MemberUserService.class);
        var pointRecords = mock(MemberPointRecordService.class);
        var memberLevels = mock(MemberLevelService.class);
        when(memberUsers.getUserByMobile(anyString())).thenAnswer(call -> member((String) call.getArgument(0)));
        when(memberUsers.getUserForUpdate(7L)).thenAnswer(call -> member("13800000001"));
        ReflectionTestUtils.setField(service, "memberUserService", memberUsers);
        ReflectionTestUtils.setField(service, "pointRecordService", pointRecords);
        ReflectionTestUtils.setField(service, "levelService", memberLevels);
        var saved = new AtomicReference<MemberYouzanImportBatchDO>();
        when(batches.insert(any(MemberYouzanImportBatchDO.class))).thenAnswer(call -> {
            MemberYouzanImportBatchDO batch = call.getArgument(0);
            batch.setId(12L); saved.set(batch); return 1;
        });
        when(snapshots.insert(any(MemberYouzanPointSnapshotDO.class))).thenAnswer(call -> {
            ((MemberYouzanPointSnapshotDO) call.getArgument(0)).setId(302L);
            return 1;
        });
        when(batches.selectByIdForUpdate(12L)).thenAnswer(call -> saved.get());
        when(jdbc.queryForList(anyString(), eq(Long.class), eq(1L), eq(9L), eq(2L))).thenReturn(List.of(2L));
        when(levels.selectList(any(LambdaQueryWrapper.class))).thenReturn(IntStream.rangeClosed(1, 5)
                .mapToObj(index -> MemberLevelDO.builder().id((long) index).name("合成等级" + index)
                        .status(0).level(index).build()).toList());
        when(levels.selectById(1L)).thenReturn(MemberLevelDO.builder().id(1L).name("合成等级1")
                .status(0).level(1).build());
        TenantContextHolder.setTenantId(1L);
        try (var security = mockStatic(SecurityFrameworkUtils.class)) {
            security.when(SecurityFrameworkUtils::getLoginUserId).thenReturn(2L);
            var error = assertThrows(ServiceException.class, () -> service.preview(csv(true), 9L));
            assertEquals(400, error.getCode());
            assertTrue(error.getMessage().contains("客户手机号"));
            verifyNoInteractions(batches, snapshots);
            var result = service.preview(csv(false), 9L);
            assertEquals(1, result.validCount());
            assertEquals(5, result.invalidCount());
            assertEquals(7, result.rows().get(0).legacyPoints());
            assertEquals("合成等级1", result.rows().get(0).levelName());
            assertNull(result.rows().get(4).legacyPoints());
            assertNull(result.rows().get(4).levelName());
            assertEquals(0, result.rows().get(5).legacyPoints());
            assertNull(result.rows().get(5).levelName());
            assertTrue(result.rows().get(2).outcome().contains("整组跳过"));
            assertEquals(result.rows().get(2).outcome(), result.rows().get(3).outcome());
            TenantContextHolder.setTenantId(3L);
            assertThrows(AccessDeniedException.class, () -> service.confirm(12L));
            TenantContextHolder.setTenantId(1L);
            // Prior batches for the same source mobile no longer block a new batch.
            when(snapshots.findBatchSnapshot(eq(12L), eq(9L), anyString(), eq(true))).thenReturn(null);
            var confirmed = service.confirm(12L);
            assertEquals(1, confirmed.importedRows());
            assertEquals("确认后按手机号匹配会员", result.rows().get(0).outcome());
            assertEquals(new MemberYouzanImportService.PreviewRow(2, "138****0001", 7, "合成等级1", "已导入现有会员"),
                    confirmed.rows().get(0));
            assertEquals(result.rows().subList(1, 6), confirmed.rows().subList(1, 6));
            verify(pointRecords).createPointRecord(7L, 7,
                    cn.iocoder.yudao.module.member.enums.point.MemberPointBizTypeEnum.YOUZAN_IMPORT, "302");
            verify(memberLevels).updateUserLevel(argThat(request -> request.getId().equals(7L)
                    && request.getLevelId().equals(1L) && request.getReason().equals("有赞会员导入")));
            assertEquals(confirmed, service.confirm(12L));
            when(batches.selectResult(12L)).thenReturn(saved.get());
            assertEquals(confirmed, service.getResult(12L));
            saved.get().setMaskedRows("[{\"rowNumber\":2,\"maskedMobile\":\"138****0001\",\"outcome\":\"待导入快照\"}]");
            var historical = service.getResult(12L).rows().get(0);
            assertEquals("138****0001", historical.maskedMobile());
            assertNull(historical.legacyPoints());
            assertNull(historical.levelName());
            verify(snapshots).insert(any(MemberYouzanPointSnapshotDO.class));
            service.preview(csv(false), 9L);
            saved.get().setExpiresAt(LocalDateTime.now().minusSeconds(1));
            assertThrows(IllegalStateException.class, () -> service.confirm(12L));
            when(levels.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of(
                    MemberLevelDO.builder().id(1L).name("合成等级1").build(),
                    MemberLevelDO.builder().id(2L).name("合成等级1").build()));
            var ambiguous = service.preview(csv(false), 9L);
            assertEquals(0, ambiguous.validCount());
            assertNull(ambiguous.rows().get(0).levelName());
            assertTrue(ambiguous.rows().get(0).outcome().contains("启用等级"));
        } finally { TenantContextHolder.clear(); }
    }
}
