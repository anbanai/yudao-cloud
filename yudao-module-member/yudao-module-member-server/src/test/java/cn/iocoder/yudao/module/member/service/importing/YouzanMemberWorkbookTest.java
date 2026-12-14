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
        cells.set(8, "黄金会员");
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
        assertEquals("黄金会员", rows.get(1).get(8));
        assertEquals("99", rows.get(1).get(11));
        assertEquals("tag,with comma", rows.get(1).get(38));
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
    void rejectsNonCsvAndHeadersWithoutTheExportTrailingEmptyColumn() {
        var xlsx = new MockMultipartFile("file", "customers.xlsx", "application/octet-stream", new byte[]{1});
        var oldHeader = new MockMultipartFile("file", "customers.csv", "text/csv",
                String.join(",", YouzanCustomerImportRules.HEADERS.subList(0, 39)).getBytes(StandardCharsets.UTF_8));

        assertThrows(IllegalArgumentException.class, () -> YouzanMemberWorkbook.read(xlsx));
        assertThrows(IllegalArgumentException.class, () -> YouzanMemberWorkbook.read(oldHeader));
    }
}
