package com.sharedledger.domain.transaction.imports.parser;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import javax.xml.parsers.ParserConfigurationException;

import org.apache.poi.EncryptedDocumentException;
import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.apache.poi.openxml4j.exceptions.OpenXML4JException;
import org.apache.poi.openxml4j.opc.OPCPackage;
import org.apache.poi.openxml4j.util.ZipSecureFile;
import org.apache.poi.poifs.filesystem.POIFSFileSystem;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.util.XMLHelper;
import org.apache.poi.xssf.eventusermodel.ReadOnlySharedStringsTable;
import org.apache.poi.xssf.eventusermodel.XSSFReader;
import org.apache.poi.xssf.eventusermodel.XSSFSheetXMLHandler;
import org.apache.poi.xssf.eventusermodel.XSSFSheetXMLHandler.SheetContentsHandler;
import org.apache.poi.xssf.model.StylesTable;
import org.apache.poi.xssf.usermodel.XSSFComment;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.XMLReader;

import com.sharedledger.global.error.ErrorCode;

/**
 * 명세서 파일을 시트별 문자열 표로 읽는다. 형식은 확장자가 아니라 내용으로 판단한다.
 * <ul>
 *   <li>xlsx: 스트리밍(SAX)으로 값만 읽는다 — 수식은 저장된 결과값, 매크로·외부 연결은 실행하지 않는다</li>
 *   <li>xls: 옛 엑셀 형식. 암호가 걸린 파일은 거절한다</li>
 *   <li>HTML: 국내 은행·카드사가 ".xls" 로 내려 주는 HTML 표</li>
 *   <li>CSV·TSV: UTF-8(BOM 포함) 또는 한국어 윈도우 인코딩(MS949)</li>
 * </ul>
 * 날짜 서식 셀은 "yyyy-MM-dd HH:mm:ss", 숫자는 쉼표 없는 수로 바꿔 지역 설정에 따라 달라지지 않게 한다.
 * 원본 파일은 메모리에서만 다루고 저장·기록하지 않는다.
 */
public final class SpreadsheetReader {

    /** 읽는 최대 행·열·셀 길이 (메모리 보호) */
    static final int MAX_ROWS = 5_000;
    static final int MAX_COLUMNS = 60;
    static final int MAX_CELL_LENGTH = 300;
    /** 엑셀 파일 전체 상한 — 압축을 풀면 수백 배로 커지는 파일로 메모리를 채우지 못하게 (시트 수·셀 수·글자 수) */
    static final int MAX_SHEETS = 20;
    static final int MAX_TOTAL_CELLS = 300_000;
    static final long MAX_TOTAL_CHARS = 4_000_000;

    private static final DateTimeFormatter ISO = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final Charset MS949 = Charset.forName("MS949");

    static {
        // 압축 폭탄 방지: 압축을 푼 항목 하나가 이보다 크면 읽지 않는다 (명세서는 보통 수 MB)
        ZipSecureFile.setMaxEntrySize(20L * 1024 * 1024);
    }

    private SpreadsheetReader() {
    }

    public record RawSheet(String name, List<List<String>> rows) {
    }

    /** 파일 하나를 읽는 동안 쓸 수 있는 셀·글자 수. 넘으면 읽기를 멈추고 거절한다 */
    static final class Budget {
        private long cells = MAX_TOTAL_CELLS;
        private long chars = MAX_TOTAL_CHARS;

        /** 빈 칸 채우기 등 글자 없는 칸 */
        void cells(int count) {
            cells -= count;
            if (cells < 0) throw new ImportFileException(ErrorCode.IMPORT_FILE_TOO_MUCH_DATA);
        }

        String take(String value) {
            String clipped = clip(value);
            cells(1);
            chars -= clipped.length();
            if (chars < 0) throw new ImportFileException(ErrorCode.IMPORT_FILE_TOO_MUCH_DATA);
            return clipped;
        }
    }

    public static List<RawSheet> read(byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            throw new ImportFileException(ErrorCode.IMPORT_FILE_EMPTY);
        }
        try {
            if (startsWith(bytes, 0x50, 0x4B, 0x03, 0x04)) return readXlsx(bytes);
            if (startsWith(bytes, 0xD0, 0xCF, 0x11, 0xE0)) return readOle2(bytes);
            String text = decodeText(bytes);
            // 문서·이미지 등 다른 바이너리 파일
            if (text.indexOf('\u0000') >= 0) throw new ImportFileException(ErrorCode.IMPORT_FILE_UNSUPPORTED);
            String head = text.stripLeading().toLowerCase(Locale.ROOT);
            if (head.startsWith("<")) return readHtml(text);
            return List.of(new RawSheet("CSV", CsvParser.parse(text)));
        } catch (ImportFileException e) {
            throw e;
        } catch (EncryptedDocumentException e) {
            throw new ImportFileException(ErrorCode.IMPORT_FILE_ENCRYPTED);
        } catch (IOException | OpenXML4JException | SAXException | ParserConfigurationException | RuntimeException e) {
            // 파일 내용은 오류 메시지·로그에 남기지 않는다
            throw new ImportFileException(ErrorCode.IMPORT_FILE_UNREADABLE);
        }
    }

    // ------------------------------------------------------------------ xlsx (스트리밍)

    private static List<RawSheet> readXlsx(byte[] bytes)
            throws IOException, OpenXML4JException, SAXException, ParserConfigurationException {
        List<RawSheet> sheets = new ArrayList<>();
        try (OPCPackage pkg = OPCPackage.open(new ByteArrayInputStream(bytes))) {
            XSSFReader reader = new XSSFReader(pkg);
            ReadOnlySharedStringsTable strings = new ReadOnlySharedStringsTable(pkg, false);
            StylesTable styles = reader.getStylesTable();
            XSSFReader.SheetIterator it = (XSSFReader.SheetIterator) reader.getSheetsData();
            Budget budget = new Budget();
            while (it.hasNext() && sheets.size() < MAX_SHEETS) {
                try (InputStream sheet = it.next()) {
                    RowCollector collector = new RowCollector(budget);
                    XMLReader parser = XMLHelper.newXMLReader();
                    parser.setContentHandler(new XSSFSheetXMLHandler(styles, null, strings, collector, new PlainFormatter(), false));
                    try {
                        parser.parse(new InputSource(sheet));
                    } catch (StopReading ignored) {
                        // 최대 행 수에 닿으면 나머지는 읽지 않는다
                    }
                    sheets.add(new RawSheet(it.getSheetName(), collector.rows));
                }
            }
        } catch (org.apache.poi.openxml4j.exceptions.InvalidFormatException e) {
            throw new ImportFileException(ErrorCode.IMPORT_FILE_UNREADABLE);
        }
        return sheets;
    }

    /** 최대 행 수에 닿으면 SAX 파싱을 멈추기 위한 신호 */
    private static final class StopReading extends RuntimeException {
        StopReading() {
            super(null, null, false, false);
        }
    }

    private static final class RowCollector implements SheetContentsHandler {
        private final List<List<String>> rows = new ArrayList<>();
        private final Budget budget;
        private List<String> current;

        RowCollector(Budget budget) {
            this.budget = budget;
        }

        @Override
        public void startRow(int rowNum) {
            // 빈 행은 시트에 없으므로 행 번호를 맞춰 빈 행을 채운다 (머리글 위치 판단에 쓰임)
            while (rows.size() < rowNum && rows.size() < MAX_ROWS) rows.add(List.of());
            if (rows.size() >= MAX_ROWS) throw new StopReading();
            current = new ArrayList<>();
        }

        @Override
        public void endRow(int rowNum) {
            rows.add(trimTrailing(current));
        }

        @Override
        public void cell(String ref, String value, XSSFComment comment) {
            int column = ref == null ? current.size() : new CellReference(ref).getCol();
            if (column >= MAX_COLUMNS) return;
            if (current.size() < column) budget.cells(column - current.size());
            while (current.size() < column) current.add("");
            current.add(budget.take(value));
        }
    }

    /** 날짜 서식은 ISO 로, 숫자는 쉼표·지수 없이 */
    private static final class PlainFormatter extends DataFormatter {
        PlainFormatter() {
            super(Locale.KOREA);
        }

        @Override
        public String formatRawCellContents(double value, int formatIndex, String formatString, boolean use1904Windowing) {
            if (DateUtil.isADateFormat(formatIndex, formatString) && DateUtil.isValidExcelDate(value)) {
                LocalDateTime dateTime = DateUtil.getLocalDateTime(value, use1904Windowing);
                return dateTime.format(ISO);
            }
            return plainNumber(value);
        }
    }

    // ------------------------------------------------------------------ xls · 암호 걸린 xlsx

    private static List<RawSheet> readOle2(byte[] bytes) throws IOException {
        try (POIFSFileSystem fs = new POIFSFileSystem(new ByteArrayInputStream(bytes))) {
            // 암호가 걸린 xlsx 는 OLE2 안에 EncryptionInfo 로 들어 있다
            if (fs.getRoot().hasEntry("EncryptionInfo")) {
                throw new ImportFileException(ErrorCode.IMPORT_FILE_ENCRYPTED);
            }
            try (HSSFWorkbook workbook = new HSSFWorkbook(fs.getRoot(), false)) {
                List<RawSheet> sheets = new ArrayList<>();
                Budget budget = new Budget();
                for (Sheet sheet : workbook) {
                    if (sheets.size() >= MAX_SHEETS) break;
                    sheets.add(new RawSheet(sheet.getSheetName(), readSheet(sheet, budget)));
                }
                return sheets;
            }
        }
    }

    private static List<List<String>> readSheet(Sheet sheet, Budget budget) {
        DataFormatter formatter = new DataFormatter(Locale.KOREA);
        List<List<String>> rows = new ArrayList<>();
        for (Row row : sheet) {
            if (row.getRowNum() >= MAX_ROWS) break;
            while (rows.size() < row.getRowNum()) rows.add(List.of());
            List<String> values = new ArrayList<>();
            int last = Math.min(Math.max(row.getLastCellNum(), 0), MAX_COLUMNS);
            for (int c = 0; c < last; c++) {
                values.add(budget.take(cellText(row.getCell(c), formatter)));
            }
            rows.add(trimTrailing(values));
        }
        return rows;
    }

    private static String cellText(Cell cell, DataFormatter formatter) {
        if (cell == null) return "";
        CellType type = cell.getCellType() == CellType.FORMULA ? cell.getCachedFormulaResultType() : cell.getCellType();
        return switch (type) {
            case NUMERIC -> DateUtil.isCellDateFormatted(cell)
                    ? cell.getLocalDateTimeCellValue().format(ISO)
                    : plainNumber(cell.getNumericCellValue());
            case STRING -> cell.getRichStringCellValue().getString();
            case BOOLEAN -> String.valueOf(cell.getBooleanCellValue());
            default -> cell.getCellType() == CellType.FORMULA ? "" : formatter.formatCellValue(cell);
        };
    }

    // ------------------------------------------------------------------ HTML 표

    private static List<RawSheet> readHtml(String html) {
        Document doc = Jsoup.parse(html);
        Element best = null;
        int bestRows = 0;
        for (Element table : doc.select("table")) {
            int count = table.select("tr").size();
            if (count > bestRows) {
                best = table;
                bestRows = count;
            }
        }
        if (best == null) throw new ImportFileException(ErrorCode.IMPORT_FILE_UNSUPPORTED);
        List<List<String>> rows = new ArrayList<>();
        for (Element tr : best.select("tr")) {
            if (rows.size() >= MAX_ROWS) break;
            List<String> values = new ArrayList<>();
            for (Element cell : tr.select("th, td")) {
                if (values.size() >= MAX_COLUMNS) break;
                values.add(clip(cell.text()));
                // 가로로 합친 칸은 그만큼 빈 칸을 채워 열 위치를 맞춘다
                int span = parseSpan(cell.attr("colspan"));
                for (int i = 1; i < span && values.size() < MAX_COLUMNS; i++) values.add("");
            }
            rows.add(trimTrailing(values));
        }
        return List.of(new RawSheet("HTML", rows));
    }

    private static int parseSpan(String value) {
        try {
            return Math.clamp(Integer.parseInt(value.trim()), 1, MAX_COLUMNS);
        } catch (NumberFormatException e) {
            return 1;
        }
    }

    // ------------------------------------------------------------------ 공통

    /** UTF-8(BOM 포함)로 읽어 보고, 깨지면 한국어 윈도우 인코딩으로 읽는다 */
    static String decodeText(byte[] bytes) {
        if (startsWith(bytes, 0xEF, 0xBB, 0xBF)) {
            return new String(bytes, 3, bytes.length - 3, StandardCharsets.UTF_8);
        }
        try {
            return StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes))
                    .toString();
        } catch (CharacterCodingException e) {
            String text = new String(bytes, MS949);
            if (text.indexOf('\u0000') >= 0) throw new ImportFileException(ErrorCode.IMPORT_FILE_UNSUPPORTED);
            return text;
        }
    }

    private static boolean startsWith(byte[] bytes, int... prefix) {
        if (bytes.length < prefix.length) return false;
        for (int i = 0; i < prefix.length; i++) {
            if ((bytes[i] & 0xFF) != prefix[i]) return false;
        }
        return true;
    }

    private static String plainNumber(double value) {
        if (Double.isNaN(value) || Double.isInfinite(value)) return "";
        return BigDecimal.valueOf(value).stripTrailingZeros().toPlainString();
    }

    static String clip(String value) {
        if (value == null) return "";
        String trimmed = value.strip();
        return trimmed.length() > MAX_CELL_LENGTH ? trimmed.substring(0, MAX_CELL_LENGTH) : trimmed;
    }

    private static List<String> trimTrailing(List<String> values) {
        int end = values.size();
        while (end > 0 && values.get(end - 1).isEmpty()) end--;
        return List.copyOf(values.subList(0, end));
    }
}
