package com.wastelink.weighbridge;

import com.wastelink.common.BizException;

import java.util.ArrayList;
import java.util.List;

/** CSV 解析：支持引号括起的字段（内含逗号、换行，引号用两个引号表示），即 Excel 另存的格式。 */
final class CsvParser {
    private CsvParser() {
    }

    /** line：这条记录在文件中的起始行号（从 1 开始） */
    record Row(int line, List<String> fields) {
    }

    /** 整行都是空格或逗号的记录跳过（Excel 常在末尾留下这种行） */
    static List<Row> parse(String text) {
        List<Row> rows = new ArrayList<>();
        List<String> fields = new ArrayList<>();
        StringBuilder field = new StringBuilder();
        boolean quoted = false;
        int line = 1, start = 1, quoteLine = 1;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (quoted) {
                if (c != '"') {
                    field.append(c);
                    if (c == '\n') {
                        line++;
                    }
                } else if (i + 1 < text.length() && text.charAt(i + 1) == '"') {
                    field.append('"');
                    i++;
                } else {
                    quoted = false;
                }
            } else if (c == '"' && field.toString().isBlank()) {
                field.setLength(0);
                quoted = true;
                quoteLine = line;
            } else if (c == ',') {
                fields.add(field.toString());
                field.setLength(0);
            } else if (c == '\n' || c == '\r') {
                if (c == '\r' && i + 1 < text.length() && text.charAt(i + 1) == '\n') {
                    i++;
                }
                fields.add(field.toString());
                field.setLength(0);
                add(rows, start, fields);
                fields = new ArrayList<>();
                start = ++line;
            } else {
                field.append(c);
            }
        }
        if (quoted) {
            throw BizException.badRequest("第 " + quoteLine + " 行的引号没有闭合");
        }
        fields.add(field.toString());
        add(rows, start, fields);
        return rows;
    }

    private static void add(List<Row> rows, int line, List<String> fields) {
        if (fields.stream().anyMatch(f -> !f.isBlank())) {
            rows.add(new Row(line, fields));
        }
    }
}
