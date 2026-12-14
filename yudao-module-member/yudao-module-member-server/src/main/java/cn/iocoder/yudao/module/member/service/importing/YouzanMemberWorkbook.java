package cn.iocoder.yudao.module.member.service.importing;

import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

final class YouzanMemberWorkbook {
    private static final int MAX_FILE_BYTES = 50_000_000;
    private static final int MAX_RECORDS = 50_001;
    private static final int MAX_FIELD_LENGTH = 1_000_000;
    private static final List<Integer> IMPORTED_COLUMNS = List.of(2, 7, 8, 11);

    private YouzanMemberWorkbook() { }

    static List<Map<Integer, String>> read(MultipartFile file) {
        if (!Objects.toString(file.getOriginalFilename(), "").toLowerCase(Locale.ROOT).endsWith(".csv")
                || file.getSize() > MAX_FILE_BYTES) {
            throw new IllegalArgumentException("请上传不超过 50 MB 的有赞 CSV 文件");
        }
        try {
            byte[] bytes = file.getBytes();
            if (bytes.length > MAX_FILE_BYTES) {
                throw new IllegalArgumentException("请上传不超过 50 MB 的有赞 CSV 文件");
            }
            String content = decodeUtf8(bytes);
            List<List<String>> records = parseCsv(content);
            if (records.isEmpty() || !YouzanCustomerImportRules.hasExpectedHeaders(records.get(0))) {
                throw new IllegalArgumentException("客户 CSV 表头不匹配，请上传有赞原始导出文件");
            }
            if (records.size() > MAX_RECORDS) {
                throw new IllegalArgumentException("单次最多导入 50000 行");
            }
            List<Map<Integer, String>> rows = new ArrayList<>(records.size());
            rows.add(headerMap(records.get(0)));
            for (int rowIndex = 1; rowIndex < records.size(); rowIndex++) {
                List<String> record = records.get(rowIndex);
                if (record.size() == 1 && record.get(0).isEmpty()) {
                    rows.add(Map.of());
                    continue;
                }
                if (record.size() < YouzanCustomerImportRules.HEADERS.size() - 1
                        || record.size() > YouzanCustomerImportRules.HEADERS.size()) {
                    throw new IllegalArgumentException("客户 CSV 列数不匹配，请上传有赞原始导出文件");
                }
                Map<Integer, String> fields = new HashMap<>();
                boolean hasValue = record.stream().anyMatch(value -> !value.isBlank());
                if (hasValue) {
                    fields.put(-1, "present");
                }
                for (int column : IMPORTED_COLUMNS) {
                    String value = record.get(column);
                    if (!value.isEmpty()) {
                        fields.put(column, value);
                    }
                }
                rows.add(fields);
            }
            return rows;
        } catch (IOException exception) {
            throw new IllegalArgumentException("客户 CSV 文件无法读取", exception);
        }
    }

    private static String decodeUtf8(byte[] bytes) throws CharacterCodingException {
        var decoder = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT);
        String content = decoder.decode(ByteBuffer.wrap(bytes)).toString();
        return content.startsWith("\uFEFF") ? content.substring(1) : content;
    }

    private static List<List<String>> parseCsv(String content) {
        List<List<String>> records = new ArrayList<>();
        List<String> record = new ArrayList<>();
        StringBuilder field = new StringBuilder();
        boolean quoted = false;
        boolean afterQuote = false;
        for (int index = 0; index < content.length(); index++) {
            char current = content.charAt(index);
            if (quoted) {
                if (current == '"') {
                    if (index + 1 < content.length() && content.charAt(index + 1) == '"') {
                        field.append('"');
                        index++;
                    } else {
                        quoted = false;
                        afterQuote = true;
                    }
                } else {
                    field.append(current);
                }
            } else if (afterQuote && current != ',' && current != '\r' && current != '\n') {
                throw new IllegalArgumentException("客户 CSV 引号格式无效");
            } else if (current == ',' || current == '\r' || current == '\n') {
                addField(record, field);
                afterQuote = false;
                if (current != ',') {
                    if (current == '\r' && index + 1 < content.length() && content.charAt(index + 1) == '\n') {
                        index++;
                    }
                    addRecord(records, record);
                    record = new ArrayList<>();
                }
            } else if (current == '"') {
                if (!field.isEmpty()) {
                    throw new IllegalArgumentException("客户 CSV 引号格式无效");
                }
                quoted = true;
            } else {
                field.append(current);
            }
            if (field.length() > MAX_FIELD_LENGTH) {
                throw new IllegalArgumentException("客户 CSV 字段过长");
            }
        }
        if (quoted) {
            throw new IllegalArgumentException("客户 CSV 引号格式无效");
        }
        if (!record.isEmpty() || !field.isEmpty() || afterQuote) {
            addField(record, field);
            addRecord(records, record);
        }
        return records;
    }

    private static void addField(List<String> record, StringBuilder field) {
        record.add(field.toString());
        field.setLength(0);
    }

    private static void addRecord(List<List<String>> records, List<String> record) {
        if (records.size() >= MAX_RECORDS) {
            throw new IllegalArgumentException("单次最多导入 50000 行");
        }
        records.add(record);
    }

    private static Map<Integer, String> headerMap(List<String> headers) {
        Map<Integer, String> result = new HashMap<>();
        for (int index = 0; index < headers.size(); index++) {
            result.put(index, headers.get(index));
        }
        return result;
    }
}
