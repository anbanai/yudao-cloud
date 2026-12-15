package cn.iocoder.yudao.module.member.service.importing;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class YouzanCustomerImportRulesTest {

    @Test
    void testTemplateContractHasExactSourceColumns() {
        assertEquals(40, YouzanCustomerImportRules.HEADERS.size());
        assertEquals("", YouzanCustomerImportRules.HEADERS.get(39));
        assertEquals(Map.of(2, 2, 7, 7, 8, 8, 11, 11),
                YouzanCustomerImportRules.resolveColumns(YouzanCustomerImportRules.HEADERS, true, true));
    }

    @Test
    void testOnlySelectedAssetsAreRequired() {
        var points = List.of("客户积分", "客户手机号");
        var level = List.of("客户手机号", "免费等级");
        assertEquals(Map.of(2, 1, 11, 0), YouzanCustomerImportRules.resolveColumns(points, true, false));
        assertEquals(Map.of(2, 0, 8, 1), YouzanCustomerImportRules.resolveColumns(level, false, true));
        assertThrows(IllegalArgumentException.class, () -> YouzanCustomerImportRules.resolveColumns(points, true, true));
        assertThrows(IllegalArgumentException.class, () -> YouzanCustomerImportRules.resolveColumns(level, true, true));
    }

    @Test
    void testValidateIdentityAndPoints() {
        assertNull(YouzanCustomerImportRules.validateIdentityAndPoints("+86 138-0000-0000", "120"));
        assertEquals("手机号缺失或格式无效",
                YouzanCustomerImportRules.validateIdentityAndPoints("invalid", "120"));
        assertEquals("客户积分必须为非负整数",
                YouzanCustomerImportRules.validateIdentityAndPoints("13800000000", "-1"));
        assertEquals("客户积分必须为非负整数",
                YouzanCustomerImportRules.validateIdentityAndPoints("13800000000", "1.5"));
    }

    @Test
    void testPointOverflowIsRejectedAndMobileIsMasked() {
        assertNull(YouzanCustomerImportRules.parseLegacyPoints("999999999999999999999"));
        assertEquals("138****0000", YouzanCustomerImportRules.maskMobile("13800000000"));
        assertEquals("***", YouzanCustomerImportRules.maskMobile("not-a-mobile"));
    }

    @Test
    void testRepeatedSnapshotsAreSkippedAndConflictsAreReported() {
        var snapshots = new HashMap<String, Integer>();
        assertEquals(YouzanCustomerImportRules.SnapshotDisposition.NEW,
                YouzanCustomerImportRules.classifySnapshot("13800000000", "10", snapshots));
        assertEquals(YouzanCustomerImportRules.SnapshotDisposition.DUPLICATE,
                YouzanCustomerImportRules.classifySnapshot("+86 138-0000-0000", "10", snapshots));
        assertEquals(YouzanCustomerImportRules.SnapshotDisposition.CONFLICT,
                YouzanCustomerImportRules.classifySnapshot("13800000000", "11", snapshots));
        assertEquals(YouzanCustomerImportRules.SnapshotDisposition.INVALID,
                YouzanCustomerImportRules.classifySnapshot("invalid", "11", snapshots));
    }

    @Test
    void testKeyedHashIsStableAndDoesNotExposeRawIdentifier() {
        String first = YouzanCustomerImportRules.keyedHash("synthetic-mobile", "synthetic-test-secret");
        assertEquals(first, YouzanCustomerImportRules.keyedHash("synthetic-mobile", "synthetic-test-secret"));
        assertNotEquals(first, YouzanCustomerImportRules.keyedHash("synthetic-mobile", "different-secret"));
        assertNotEquals("synthetic-mobile", first);
    }
}
