package com.sharedledger.domain.transaction.imports.parser;

import java.util.ArrayList;
import java.util.List;

/**
 * CSV·TSV 를 문자열 표로 나눈다 (RFC 4180: 큰따옴표로 감싼 칸 안의 구분자·줄바꿈·"" 허용).
 * 구분자는 앞쪽 줄에서 쉼표·탭·세미콜론 중 가장 많이 나온 것으로 정한다.
 */
final class CsvParser {

    private CsvParser() {
    }

    static List<List<String>> parse(String text) {
        char delimiter = detectDelimiter(text);
        List<List<String>> rows = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder cell = new StringBuilder();
        boolean quoted = false;
        int i = 0;
        int n = text.length();
        while (i < n && rows.size() < SpreadsheetReader.MAX_ROWS) {
            char c = text.charAt(i);
            if (quoted) {
                if (c == '"') {
                    if (i + 1 < n && text.charAt(i + 1) == '"') {
                        cell.append('"');
                        i++;
                    } else {
                        quoted = false;
                    }
                } else if (cell.length() < SpreadsheetReader.MAX_CELL_LENGTH * 2) {
                    cell.append(c);
                }
            } else if (c == '"' && cell.toString().isBlank()) {
                cell.setLength(0);
                quoted = true;
            } else if (c == delimiter) {
                addCell(row, cell);
            } else if (c == '\r' || c == '\n') {
                if (c == '\r' && i + 1 < n && text.charAt(i + 1) == '\n') i++;
                addCell(row, cell);
                rows.add(trimTrailing(row));
                row = new ArrayList<>();
            } else if (cell.length() < SpreadsheetReader.MAX_CELL_LENGTH * 2) {
                cell.append(c);
            }
            i++;
        }
        if (!cell.isEmpty() || !row.isEmpty()) {
            addCell(row, cell);
            rows.add(trimTrailing(row));
        }
        return rows;
    }

    private static void addCell(List<String> row, StringBuilder cell) {
        if (row.size() < SpreadsheetReader.MAX_COLUMNS) row.add(SpreadsheetReader.clip(cell.toString()));
        cell.setLength(0);
    }

    private static List<String> trimTrailing(List<String> values) {
        int end = values.size();
        while (end > 0 && values.get(end - 1).isEmpty()) end--;
        return List.copyOf(values.subList(0, end));
    }

    private static char detectDelimiter(String text) {
        String sample = text.length() > 4000 ? text.substring(0, 4000) : text;
        int commas = count(sample, ',');
        int tabs = count(sample, '\t');
        int semicolons = count(sample, ';');
        if (tabs > commas && tabs >= semicolons) return '\t';
        if (semicolons > commas && semicolons > tabs) return ';';
        return ',';
    }

    private static int count(String s, char c) {
        int total = 0;
        for (int i = 0; i < s.length(); i++) if (s.charAt(i) == c) total++;
        return total;
    }
}
