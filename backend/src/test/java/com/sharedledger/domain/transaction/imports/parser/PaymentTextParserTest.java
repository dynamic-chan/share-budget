package com.sharedledger.domain.transaction.imports.parser;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.sharedledger.domain.transaction.entity.TransactionType;
import com.sharedledger.domain.transaction.imports.parser.StatementParser.ParsedRow;
import com.sharedledger.domain.transaction.imports.parser.StatementParser.Status;

/**
 * 결제 문자 읽기 (D-35 3단계). 예시는 카드사가 보내는 흔한 형식을 본떠 이름·번호를 바꾼 것이다.
 */
class PaymentTextParserTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 11, 26);

    @Test
    void 한_줄_형식_카드_승인_문자() {
        ParsedRow row = one("[Web발신]\n신한카드(1234)승인 홍*동 12,500원(일시불)11/26 13:45 스타벅스 누적1,234,567원");

        assertRow(row, "2026-11-26", "스타벅스", "12500", Status.OK);
        assertThat(row.type()).isEqualTo(TransactionType.EXPENSE);
    }

    @Test
    void 여러_줄_형식_카드_승인_문자() {
        ParsedRow row = one("""
                [Web발신]
                KB국민카드1234승인
                홍*동님
                8,900원 일시불
                11/25 08:12
                GS25 역삼점
                누적532,100원
                """);

        assertRow(row, "2026-11-25", "GS25 역삼점", "8900", Status.OK);
    }

    @Test
    void 날짜_뒤에_금액이_오는_형식() {
        assertRow(one("BC카드(5678) 홍*동님 11/24 19:30 32,000원 일시불 교촌치킨"), "2026-11-24", "교촌치킨", "32000", Status.OK);
    }

    @Test
    void 할부_결제는_할부_문구를_빼고_전체_금액() {
        assertRow(one("""
                [Web발신]
                삼성1234승인 홍*동
                1,200,000원 03개월
                11/20 14:02 하이마트
                누적1,500,000원
                """), "2026-11-20", "하이마트", "1200000", Status.OK);
    }

    @Test
    void 승인취소는_취소로_표시한다() {
        ParsedRow row = one("[Web발신]\n신한카드(1234)승인취소 홍*동 12,500원 11/26 13:50 스타벅스");

        assertRow(row, "2026-11-26", "스타벅스", "12500", Status.CANCELLED);
    }

    @Test
    void 여러_문자를_한꺼번에_붙여넣으면_하나씩_나눈다() {
        List<ParsedRow> rows = PaymentTextParser.parse("""
                [Web발신]
                현대카드 M 승인
                홍*동
                4,500원 일시불
                11/26 09:10
                메가커피
                누적100,000원
                [Web발신]
                현대카드 M 승인
                홍*동
                15,000원 일시불
                11/26 12:30
                김밥천국
                누적115,000원
                """, TODAY);

        assertThat(rows).extracting(ParsedRow::title).containsExactly("메가커피", "김밥천국");
        assertThat(rows).extracting(ParsedRow::rowNumber).containsExactly(1, 2);
    }

    @Test
    void 발신_표시_없이_이어_붙은_문자도_머리줄로_나눈다() {
        List<ParsedRow> rows = PaymentTextParser.parse("""
                우리(1234)승인
                홍*동님
                6,000원 일시불
                11/23 10:00
                파리바게뜨
                우리(1234)승인
                홍*동님
                7,000원 일시불
                11/23 18:00
                올리브영
                """, TODAY);

        assertThat(rows).extracting(ParsedRow::title).containsExactly("파리바게뜨", "올리브영");
    }

    @Test
    void 연말에_받은_다음해_날짜가_아니라_작년_날짜로_본다() {
        ParsedRow row = PaymentTextParser.parse("신한카드(1234)승인 홍*동 5,000원 12/30 10:00 다이소",
                LocalDate.of(2027, 1, 2)).getFirst();

        assertThat(row.date()).isEqualTo(LocalDate.of(2026, 12, 30));
    }

    @Test
    void 은행_입금_문자는_수입() {
        ParsedRow row = one("[Web발신]\n[KB]11/25 09:00\n123456**789\n입금 2,500,000원\n주식회사같이\n잔액3,000,000원");

        assertRow(row, "2026-11-25", "주식회사같이", "2500000", Status.OK);
        assertThat(row.type()).isEqualTo(TransactionType.INCOME);
    }

    @Test
    void 원_표시가_없는_은행_출금_문자() {
        ParsedRow row = one("[Web발신]\n[KB]11/25 21:00\n123456**789\n홍*동\n전자금융출금\n50,000\n잔액1,000,000");

        assertRow(row, "2026-11-25", "전자금융출금", "50000", Status.OK);
        assertThat(row.type()).isEqualTo(TransactionType.EXPENSE);
    }

    @Test
    void 외화_결제는_읽지_않는다() {
        ParsedRow row = one("신한카드(1234)승인 홍*동 USD 12.99 11/26 03:00 NETFLIX.COM");

        assertThat(row.status()).isEqualTo(Status.INVALID);
        assertThat(row.message()).contains("원화");
        // 12.99 를 날짜로 읽지 않고, 시각이 가맹점에 섞이지 않는다
        assertThat(row.date()).isEqualTo(TODAY);
        assertThat(row.title()).isEqualTo("NETFLIX COM");
    }

    @Test
    void 날짜가_없으면_오늘로_넣고_알린다() {
        ParsedRow row = one("롯데카드 승인 홍*동 9,000원 일시불 이마트24");

        assertRow(row, "2026-11-26", "이마트24", "9000", Status.OK);
        assertThat(row.message()).contains("오늘");
    }

    @Test
    void 금액도_날짜도_없는_글은_건너뛴다() {
        assertThat(PaymentTextParser.parse("안녕하세요\n\n신한카드(1234)승인 홍*동 3,000원 11/26 08:00 편의점", TODAY))
                .singleElement().satisfies(r -> assertThat(r.title()).isEqualTo("편의점"));
        assertThat(PaymentTextParser.parse("   ", TODAY)).isEmpty();
    }

    @Test
    void 누적_금액만_있는_문자는_금액을_찾지_못한다() {
        ParsedRow row = one("신한카드(1234) 11/26 13:45 누적1,234,567원");

        assertThat(row.status()).isEqualTo(Status.INVALID);
    }

    private static ParsedRow one(String text) {
        List<ParsedRow> rows = PaymentTextParser.parse(text, TODAY);
        assertThat(rows).hasSize(1);
        return rows.getFirst();
    }

    private static void assertRow(ParsedRow row, String date, String title, String amount, Status status) {
        assertThat(row.date()).isEqualTo(LocalDate.parse(date));
        assertThat(row.title()).isEqualTo(title);
        assertThat(row.amount()).isEqualByComparingTo(new BigDecimal(amount));
        assertThat(row.status()).isEqualTo(status);
    }
}
