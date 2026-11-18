package com.sharedledger.domain.transaction.imports;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import com.sharedledger.domain.transaction.entity.TransactionType;
import com.sharedledger.domain.transaction.imports.parser.ColumnDetector;
import com.sharedledger.domain.transaction.imports.parser.ColumnMapping;
import com.sharedledger.domain.transaction.imports.parser.ImportFingerprint;
import com.sharedledger.domain.transaction.imports.parser.StatementParser;
import com.sharedledger.domain.transaction.imports.parser.StatementParser.ParsedRow;
import com.sharedledger.domain.transaction.imports.parser.StatementParser.Status;
import com.sharedledger.domain.transaction.imports.parser.ValueParsers;

/** 명세서 값 읽기·열 인식·행 해석 (순수 로직) */
class StatementParsingTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 11, 18);

    @Nested
    class 값_읽기 {

        @Test
        void 여러_날짜_형식을_읽고_연도가_없으면_오늘_이전의_가장_가까운_날로_본다() {
            assertThat(ValueParsers.parseDate("2026-11-03 12:30:00", TODAY)).contains(LocalDate.of(2026, 11, 3));
            assertThat(ValueParsers.parseDate("2026.11.3", TODAY)).contains(LocalDate.of(2026, 11, 3));
            assertThat(ValueParsers.parseDate("2026년 11월 03일", TODAY)).contains(LocalDate.of(2026, 11, 3));
            assertThat(ValueParsers.parseDate("20261103", TODAY)).contains(LocalDate.of(2026, 11, 3));
            assertThat(ValueParsers.parseDate("26/11/03", TODAY)).contains(LocalDate.of(2026, 11, 3));
            assertThat(ValueParsers.parseDate("11/03", TODAY)).contains(LocalDate.of(2026, 11, 3));
            assertThat(ValueParsers.parseDate("12/28", TODAY)).contains(LocalDate.of(2025, 12, 28));   // 작년 12월
            assertThat(ValueParsers.parseDate("2026-02-30", TODAY)).isEmpty();
            assertThat(ValueParsers.parseDate("합계", TODAY)).isEmpty();
        }

        @Test
        void 금액은_쉼표_원_기호를_지우고_음수_표기를_읽는다() {
            assertThat(ValueParsers.parseAmount("4,500원")).contains(new BigDecimal("4500"));
            assertThat(ValueParsers.parseAmount("₩ 12,000")).contains(new BigDecimal("12000"));
            assertThat(ValueParsers.parseAmount("-3,000")).contains(new BigDecimal("-3000"));
            assertThat(ValueParsers.parseAmount("(3,000)")).contains(new BigDecimal("-3000"));
            assertThat(ValueParsers.parseAmount("3,000-")).contains(new BigDecimal("-3000"));
            assertThat(ValueParsers.parseAmount("12.34")).contains(new BigDecimal("12.34"));
            assertThat(ValueParsers.parseAmount("-")).isEmpty();
            assertThat(ValueParsers.parseAmount("일시불")).isEmpty();
        }

        @Test
        void 거래명의_카드_계좌_번호는_뒤_4자리만_남긴다() {
            assertThat(ValueParsers.cleanTitle("  이체   1234-5678-9012-3456 홍길동 "))
                    .isEqualTo("이체 ****3456 홍길동");
            assertThat(ValueParsers.cleanTitle("카드 9410-****-****-1234")).isEqualTo("카드 ****1234");
            assertThat(ValueParsers.cleanTitle("GS25 역삼점 2026")).isEqualTo("GS25 역삼점 2026");   // 짧은 숫자는 그대로
            assertThat(ValueParsers.cleanTitle("가".repeat(150))).hasSize(100);
            assertThat(ValueParsers.merchantKey(" Starbucks  강남 ")).isEqualTo("starbucks강남");
        }

        @Test
        void 지문은_금액_표기와_내용의_공백에_흔들리지_않고_순번이_다르면_다르다() {
            LocalDate d = LocalDate.of(2026, 11, 3);
            String a = ImportFingerprint.of(1L, d, new BigDecimal("4500"), TransactionType.EXPENSE, "스타벅스 강남", 0);
            String b = ImportFingerprint.of(1L, d, new BigDecimal("4500.00"), TransactionType.EXPENSE, "스타벅스강남", 0);
            String c = ImportFingerprint.of(1L, d, new BigDecimal("4500"), TransactionType.EXPENSE, "스타벅스 강남", 1);
            String otherBook = ImportFingerprint.of(2L, d, new BigDecimal("4500"), TransactionType.EXPENSE, "스타벅스 강남", 0);
            assertThat(a).hasSize(64).isEqualTo(b).isNotEqualTo(c).isNotEqualTo(otherBook);
        }
    }

    @Nested
    class 열_인식 {

        @Test
        void 카드_명세서는_안내_행_아래_머리글에서_이용금액을_고른다() {
            List<List<String>> rows = List.of(
                    List.of("OO카드 이용내역"),
                    List.of(),
                    List.of("이용일자", "이용카드", "가맹점명", "이용금액", "할부개월", "결제예정금액", "취소여부"));

            Optional<ColumnMapping> m = ColumnDetector.detect(rows);

            assertThat(m).contains(new ColumnMapping(2, 0, 2, 3, null, null, 6, null));
        }

        @Test
        void 은행_명세서는_출금액_입금액을_따로_고르고_잔액은_쓰지_않는다() {
            List<List<String>> rows = List.of(List.of("거래일시", "적요", "기재내용", "출금액", "입금액", "잔액", "거래점"));

            Optional<ColumnMapping> m = ColumnDetector.detect(rows);

            assertThat(m).contains(new ColumnMapping(0, 0, 2, null, 3, 4, null, null));
        }

        @Test
        void 금액_한_열과_입출금_구분_열이_있는_양식() {
            List<List<String>> rows = List.of(List.of("거래일자", "구분", "내용", "거래금액", "잔액"));

            assertThat(ColumnDetector.detect(rows)).contains(new ColumnMapping(0, 0, 2, 3, null, null, null, 1));
        }

        @Test
        void 머리글이_없으면_자동_인식하지_않는다() {
            List<List<String>> rows = List.of(List.of("2026-11-03", "마트", "12000"));

            assertThat(ColumnDetector.detect(rows)).isEmpty();
            assertThat(ColumnDetector.guessHeaderRow(rows)).isEqualTo(-1);
        }
    }

    @Nested
    class 행_해석 {

        @Test
        void 카드_명세서_취소_환불_합계_해외결제를_구분한다() {
            List<List<String>> rows = List.of(
                    List.of("이용일자", "가맹점명", "이용금액", "취소여부"),
                    List.of("2026-11-03", "스타벅스", "4,500", ""),
                    List.of("2026-11-04", "마트", "12,000", "승인취소"),
                    List.of("2026-11-05", "환불가게", "-3,000", ""),
                    List.of("2026-11-06", "AMAZON", "12.34", ""),
                    List.of("어제", "이상한행", "1,000", ""),
                    List.of(),
                    List.of("합계", "", "15,500", ""));
            ColumnMapping m = ColumnDetector.detect(rows).orElseThrow();

            List<ParsedRow> parsed = StatementParser.parse(rows, m, TODAY);

            assertThat(parsed).extracting(ParsedRow::status)
                    .containsExactly(Status.OK, Status.CANCELLED, Status.CANCELLED, Status.INVALID, Status.INVALID);
            assertThat(parsed.get(0)).satisfies(r -> {
                assertThat(r.rowNumber()).isEqualTo(2);
                assertThat(r.date()).isEqualTo(LocalDate.of(2026, 11, 3));
                assertThat(r.amount()).isEqualByComparingTo("4500");
                assertThat(r.type()).isEqualTo(TransactionType.EXPENSE);
            });
            assertThat(parsed.get(2).amount()).isEqualByComparingTo("3000");          // 환불은 절댓값
            assertThat(parsed.get(3).message()).contains("원 단위");
            assertThat(parsed.get(4).message()).contains("날짜");
        }

        @Test
        void 은행_명세서는_출금이_지출_입금이_수입이다() {
            List<List<String>> rows = List.of(
                    List.of("거래일시", "적요", "출금액", "입금액", "잔액"),
                    List.of("2026.11.03 09:10", "편의점", "3,000", "0", "97,000"),
                    List.of("2026.11.04 10:00", "급여", "", "2,500,000", "2,597,000"),
                    List.of("2026.11.05 11:00", "이상", "1,000", "1,000", "2,597,000"));
            ColumnMapping m = ColumnDetector.detect(rows).orElseThrow();

            List<ParsedRow> parsed = StatementParser.parse(rows, m, TODAY);

            assertThat(parsed).extracting(ParsedRow::type, ParsedRow::status).containsExactly(
                    org.assertj.core.groups.Tuple.tuple(TransactionType.EXPENSE, Status.OK),
                    org.assertj.core.groups.Tuple.tuple(TransactionType.INCOME, Status.OK),
                    org.assertj.core.groups.Tuple.tuple(TransactionType.EXPENSE, Status.INVALID));
            assertThat(parsed.get(1).amount()).isEqualByComparingTo("2500000");
        }

        @Test
        void 직접_고른_열로_머리글_없는_파일을_읽는다() {
            List<List<String>> rows = List.of(
                    List.of("11/03", "마트", "12000"),
                    List.of("11/04", "", "500"));

            List<ParsedRow> parsed = StatementParser.parse(rows, new ColumnMapping(-1, 0, 1, 2, null, null, null, null), TODAY);

            assertThat(parsed).hasSize(2);
            assertThat(parsed.get(0).rowNumber()).isEqualTo(1);
            assertThat(parsed.get(1).title()).isEqualTo("(내용 없음)");
        }
    }
}
