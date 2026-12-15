package cn.iocoder.yudao.module.member.service.importing;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.*;

class YouzanMemberWorkbookTest {

    @Test
    void readsBomCsvWithTheExactYouzanExportHeaderAndQuotedFields() {
        var cells = new ArrayList<>(Collections.nCopies(40, ""));
        cells.set(0, "客户");
        cells.set(2, "13800000001");
        cells.set(6, "是");
        cells.set(7, "12");
        cells.set(8, "\"黄金,会员\"");
        cells.set(11, "99");
        cells.set(38, "\"tag,with comma\"");
        String csv = "\uFEFF" + String.join(",", YouzanCustomerImportRules.HEADERS) + "\r\n"
                + String.join(",", cells.subList(0, 39)) + "\r\n";
        var file = new MockMultipartFile("file", "customers.csv", "text/csv", csv.getBytes(StandardCharsets.UTF_8));

        var rows = YouzanMemberWorkbook.read(file);

        assertEquals(2, rows.size());
        assertEquals(40, rows.get(0).size());
        assertEquals("", rows.get(0).get(39));
        assertEquals("13800000001", rows.get(1).get(2));
        assertEquals("12", rows.get(1).get(7));
        assertEquals("黄金,会员", rows.get(1).get(8));
        assertEquals("99", rows.get(1).get(11));
        assertFalse(rows.get(1).containsKey(38));
    }

    @Test
    void acceptsFiftyThousandDataRowsAndRejectsTheNextRow() {
        String header = String.join(",", YouzanCustomerImportRules.HEADERS) + "\n";
        String dataRow = String.join(",", Collections.nCopies(40, "")) + "\n";
        String fiftyThousandRows = header + dataRow.repeat(50_000);
        var accepted = new MockMultipartFile("file", "customers.csv", "text/csv",
                fiftyThousandRows.getBytes(StandardCharsets.UTF_8));
        var rejected = new MockMultipartFile("file", "customers.csv", "text/csv",
                (fiftyThousandRows + dataRow).getBytes(StandardCharsets.UTF_8));

        assertEquals(50_001, YouzanMemberWorkbook.read(accepted).size());
        var exception = assertThrows(IllegalArgumentException.class, () -> YouzanMemberWorkbook.read(rejected));
        assertTrue(exception.getMessage().contains("50000"));
    }

    @Test
    void acceptsExportWithoutTrailingEmptyColumn() {
        String header = String.join(",", YouzanCustomerImportRules.HEADERS.subList(0, 39));
        var cells = new ArrayList<>(Collections.nCopies(39, ""));
        cells.set(2, "13800000001");
        cells.set(11, "10");
        var rows = YouzanMemberWorkbook.read(csv(header + "\n" + String.join(",", cells)));
        assertEquals("10", rows.get(1).get(11));
    }

    @Test
    void mapsReorderedColumnsByNameAndIgnoresUnrelatedFields() {
        var file = csv("\uFEFF 客户积分 ,付费等级,客户手机号,新增字段,成长值,\"免费等级\"\r\n"
                + "23,其他等级,13800000001,\"备注,内容\",7,黄金会员\r\n");
        var row = YouzanMemberWorkbook.read(file).get(1);
        assertEquals("13800000001", row.get(2));
        assertEquals("7", row.get(7));
        assertEquals("黄金会员", row.get(8));
        assertEquals("23", row.get(11));
    }

    @Test
    void rejectsMissingOrDuplicateAssetColumnsAndMisalignedRows() {
        var missing = assertThrows(IllegalArgumentException.class, () -> YouzanMemberWorkbook.read(
                csv("客户手机号,成长值,免费等级,消费金额\n13800000001,4,黄金会员,88")));
        assertTrue(missing.getMessage().contains("客户积分"));
        var duplicate = assertThrows(IllegalArgumentException.class, () -> YouzanMemberWorkbook.read(
                csv("客户手机号,成长值,免费等级,客户积分, 客户积分 \n13800000001,4,黄金会员,88,9")));
        assertTrue(duplicate.getMessage().contains("重复"));
        var mismatch = assertThrows(IllegalArgumentException.class, () -> YouzanMemberWorkbook.read(
                csv("客户手机号,成长值,免费等级,客户积分\n13800000001,4,88")));
        assertTrue(mismatch.getMessage().contains("第 2 行"));
        assertFalse(mismatch.getMessage().contains("13800000001"));
    }

    @Test
    void onlyAllowsOneEmptyTrailingFieldBeyondNamedColumns() {
        String header = "客户手机号,免费等级,客户积分";
        String data = "13800000001,黄金会员,35";
        assertEquals("35", YouzanMemberWorkbook.read(csv(header + "\n" + data + ",")).get(1).get(11));
        assertEquals("35", YouzanMemberWorkbook.read(csv(header + ",\n" + data)).get(1).get(11));
        assertThrows(IllegalArgumentException.class, () -> YouzanMemberWorkbook.read(csv(header + ",\n" + data + ",99")));
        assertThrows(IllegalArgumentException.class, () -> YouzanMemberWorkbook.read(csv(header + ",\n" + data + ",99,")));
    }

    @Test
    void rejectsNonCsv() {
        var xlsx = new MockMultipartFile("file", "customers.xlsx", "application/octet-stream", new byte[]{1});
        assertThrows(IllegalArgumentException.class, () -> YouzanMemberWorkbook.read(xlsx));
    }

    private MockMultipartFile csv(String content) {
        return new MockMultipartFile("file", "customers.csv", "text/csv", content.getBytes(StandardCharsets.UTF_8));
    }
}
