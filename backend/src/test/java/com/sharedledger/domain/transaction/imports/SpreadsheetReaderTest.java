package com.sharedledger.domain.transaction.imports;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;

import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.apache.poi.openxml4j.opc.OPCPackage;
import org.apache.poi.poifs.crypt.EncryptionInfo;
import org.apache.poi.poifs.crypt.EncryptionMode;
import org.apache.poi.poifs.crypt.Encryptor;
import org.apache.poi.poifs.filesystem.POIFSFileSystem;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import com.sharedledger.domain.transaction.imports.parser.ImportFileException;
import com.sharedledger.domain.transaction.imports.parser.SpreadsheetReader;
import com.sharedledger.domain.transaction.imports.parser.SpreadsheetReader.RawSheet;
import com.sharedledger.global.error.ErrorCode;

/** 명세서 파일 읽기: 형식은 확장자가 아니라 내용으로 판단한다 */
class SpreadsheetReaderTest {

    @Test
    void xlsx_는_날짜를_ISO_로_숫자는_쉼표_없이_읽고_수식은_저장된_값만_쓴다() throws Exception {
        byte[] bytes = workbook(new XSSFWorkbook());

        List<RawSheet> sheets = SpreadsheetReader.read(bytes);

        assertThat(sheets).hasSize(2);
        assertThat(sheets.get(0).name()).isEqualTo("이용내역");
        List<List<String>> rows = sheets.get(0).rows();
        assertThat(rows.get(0)).containsExactly("카드 이용내역");
        assertThat(rows.get(1)).isEmpty();                                   // 빈 행도 자리를 지킨다
        assertThat(rows.get(2)).containsExactly("이용일자", "가맹점명", "이용금액");
        assertThat(rows.get(3)).containsExactly("2026-11-03 12:30:00", "스타벅스", "12345");
        assertThat(rows.get(4)).containsExactly("2026-11-04 00:00:00", "", "1500.5");
    }

    @Test
    void 옛_엑셀_xls_도_읽는다() throws Exception {
        List<List<String>> rows = SpreadsheetReader.read(workbook(new HSSFWorkbook())).get(0).rows();

        assertThat(rows.get(2)).containsExactly("이용일자", "가맹점명", "이용금액");
        assertThat(rows.get(3)).containsExactly("2026-11-03 12:30:00", "스타벅스", "12345");
    }

    @Test
    void 비밀번호가_걸린_엑셀은_거절한다() throws Exception {
        byte[] plain = workbook(new XSSFWorkbook());
        POIFSFileSystem fs = new POIFSFileSystem();
        Encryptor encryptor = new EncryptionInfo(EncryptionMode.agile).getEncryptor();
        encryptor.confirmPassword("secret");
        try (OPCPackage pkg = OPCPackage.open(new ByteArrayInputStream(plain));
             OutputStream os = encryptor.getDataStream(fs)) {
            pkg.save(os);
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        fs.writeFilesystem(out);
        fs.close();

        assertThatThrownBy(() -> SpreadsheetReader.read(out.toByteArray()))
                .isInstanceOf(ImportFileException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.IMPORT_FILE_ENCRYPTED);
    }

    @Test
    void CSV_는_UTF8_BOM_과_따옴표_안의_쉼표를_처리한다() {
        byte[] bom = {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF};
        byte[] text = "날짜,내용,금액\n2026-11-03,\"카페, 강남\",\"4,500\"\n".getBytes(StandardCharsets.UTF_8);
        byte[] bytes = new byte[bom.length + text.length];
        System.arraycopy(bom, 0, bytes, 0, bom.length);
        System.arraycopy(text, 0, bytes, bom.length, text.length);

        List<List<String>> rows = SpreadsheetReader.read(bytes).get(0).rows();

        assertThat(rows.get(0)).containsExactly("날짜", "내용", "금액");
        assertThat(rows.get(1)).containsExactly("2026-11-03", "카페, 강남", "4,500");
    }

    @Test
    void 한국어_윈도우_인코딩_CSV_와_탭_구분도_읽는다() {
        byte[] bytes = "거래일시\t적요\t출금액\n2026.11.03\t편의점\t3,000\n".getBytes(Charset.forName("MS949"));

        List<List<String>> rows = SpreadsheetReader.read(bytes).get(0).rows();

        assertThat(rows.get(0)).containsExactly("거래일시", "적요", "출금액");
        assertThat(rows.get(1)).containsExactly("2026.11.03", "편의점", "3,000");
    }

    @Test
    void 확장자가_xls_인_HTML_표는_행이_가장_많은_표를_읽는다() {
        String html = """
                <html><body>
                <table><tr><td>조회기간</td><td>2026.11.01~2026.11.30</td></tr></table>
                <table>
                  <tr><th>거래일자</th><th>내용</th><th colspan="2">금액</th></tr>
                  <tr><td>2026-11-03</td><td>마트</td><td>12,000</td><td>x</td></tr>
                  <tr><td>2026-11-04</td><td>약국</td><td>3,500</td><td></td></tr>
                </table></body></html>
                """;

        List<List<String>> rows = SpreadsheetReader.read(html.getBytes(Charset.forName("MS949"))).get(0).rows();

        assertThat(rows).hasSize(3);
        assertThat(rows.get(0)).containsExactly("거래일자", "내용", "금액");     // 합친 칸 뒤 빈 칸은 잘라 낸다
        assertThat(rows.get(1)).containsExactly("2026-11-03", "마트", "12,000", "x");
    }

    @Test
    void 빈_파일과_다른_바이너리_파일은_거절한다() {
        assertThatThrownBy(() -> SpreadsheetReader.read(new byte[0]))
                .extracting("errorCode").isEqualTo(ErrorCode.IMPORT_FILE_EMPTY);
        byte[] png = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0x0D, 'I', 'H', 'D', 'R'};
        assertThatThrownBy(() -> SpreadsheetReader.read(png))
                .extracting("errorCode").isEqualTo(ErrorCode.IMPORT_FILE_UNSUPPORTED);
        byte[] brokenZip = {0x50, 0x4B, 0x03, 0x04, 1, 2, 3, 4, 5};
        assertThatThrownBy(() -> SpreadsheetReader.read(brokenZip))
                .extracting("errorCode").isEqualTo(ErrorCode.IMPORT_FILE_UNREADABLE);
    }

    @Test
    void 시트가_너무_많으면_앞의_시트만_읽는다() throws Exception {
        try (Workbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            for (int i = 0; i < 30; i++) wb.createSheet("시트" + i).createRow(0).createCell(0).setCellValue("값");
            wb.write(out);

            assertThat(SpreadsheetReader.read(out.toByteArray())).hasSize(20);
        }
    }

    @Test
    void 파일_전체의_글자가_너무_많으면_읽다가_거절한다() throws Exception {
        // 같은 긴 글자를 셀마다 참조하면 파일은 작아도 읽은 뒤 메모리는 셀 수만큼 커진다
        String longText = "가".repeat(300);
        for (Workbook wb : List.<Workbook>of(new XSSFWorkbook(), new HSSFWorkbook())) {
            try (wb; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                Sheet sheet = wb.createSheet("많음");
                for (int r = 0; r < 2_000; r++) {
                    Row row = sheet.createRow(r);
                    for (int c = 0; c < 10; c++) row.createCell(c).setCellValue(longText);
                }
                wb.write(out);

                assertThatThrownBy(() -> SpreadsheetReader.read(out.toByteArray()))
                        .isInstanceOf(ImportFileException.class)
                        .extracting("errorCode").isEqualTo(ErrorCode.IMPORT_FILE_TOO_MUCH_DATA);
            }
        }
    }

    private static byte[] workbook(Workbook wb) throws Exception {
        try (wb) {
            Sheet sheet = wb.createSheet("이용내역");
            sheet.createRow(0).createCell(0).setCellValue("카드 이용내역");
            Row header = sheet.createRow(2);
            header.createCell(0).setCellValue("이용일자");
            header.createCell(1).setCellValue("가맹점명");
            header.createCell(2).setCellValue("이용금액");

            CellStyle dateStyle = wb.createCellStyle();
            dateStyle.setDataFormat(wb.getCreationHelper().createDataFormat().getFormat("yyyy.mm.dd hh:mm"));
            CellStyle commaStyle = wb.createCellStyle();
            commaStyle.setDataFormat(wb.getCreationHelper().createDataFormat().getFormat("#,##0"));

            Row r1 = sheet.createRow(3);
            Cell d1 = r1.createCell(0);
            d1.setCellValue(LocalDateTime.of(2026, 11, 3, 12, 30));
            d1.setCellStyle(dateStyle);
            r1.createCell(1).setCellValue("스타벅스");
            Cell a1 = r1.createCell(2);
            a1.setCellValue(12345);
            a1.setCellStyle(commaStyle);

            Row r2 = sheet.createRow(4);
            Cell d2 = r2.createCell(0);
            d2.setCellValue(LocalDateTime.of(2026, 11, 4, 0, 0));
            d2.setCellStyle(dateStyle);
            Cell f = r2.createCell(2);
            f.setCellFormula("1000+500.5");
            wb.getCreationHelper().createFormulaEvaluator().evaluateFormulaCell(f);

            wb.createSheet("안내").createRow(0).createCell(0).setCellValue("참고");
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            wb.write(out);
            return out.toByteArray();
        }
    }
}
