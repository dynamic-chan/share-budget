package com.sharedledger.domain.transaction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.sharedledger.domain.transaction.entity.ShareType;
import com.sharedledger.domain.transaction.service.ShareCalculator;
import com.sharedledger.domain.transaction.service.ShareCalculator.ShareInput;
import com.sharedledger.domain.transaction.service.ShareCalculator.ShareResult;
import com.sharedledger.global.error.BusinessException;
import com.sharedledger.global.error.ErrorCode;

/** 부담액 계산 (D-04, D-11): 합계 = 금액, 원 단위, 나머지는 결제자 */
class ShareCalculatorTest {

    private static final Long A = 1L;
    private static final Long B = 2L;
    private static final Long C = 3L;

    @Test
    void 일엔빵은_원_단위로_나누고_나머지는_결제자에게_준다() {
        List<ShareResult> result = calc("10000", ShareType.EQUAL, B, ShareInput.of(A), ShareInput.of(B), ShareInput.of(C));

        assertThat(amounts(result)).containsExactly("3333", "3334", "3333");
        assertSum(result, "10000");
    }

    @Test
    void 결제자가_부담자에_없으면_나머지는_첫_부담자에게_준다() {
        List<ShareResult> result = calc("10000", ShareType.EQUAL, C, ShareInput.of(A), ShareInput.of(B));

        assertThat(amounts(result)).containsExactly("5000", "5000");
        assertThat(amounts(calc("10001", ShareType.EQUAL, C, ShareInput.of(A), ShareInput.of(B))))
                .containsExactly("5001", "5000");
    }

    @Test
    void 혼자_부담하면_전액이다() {
        assertThat(amounts(calc("12345", ShareType.EQUAL, A, ShareInput.of(A)))).containsExactly("12345");
    }

    @Test
    void 비율은_백분율로_계산하고_나머지는_결제자에게_준다() {
        List<ShareResult> result = calc("10001", ShareType.RATIO, A,
                new ShareInput(A, new BigDecimal("60"), null), new ShareInput(B, new BigDecimal("40"), null));

        assertThat(amounts(result)).containsExactly("6001", "4000");
        assertThat(result.get(0).ratio()).isEqualByComparingTo("60");
        assertSum(result, "10001");
    }

    @Test
    void 소수점_비율도_합계가_맞는다() {
        List<ShareResult> result = calc("100000", ShareType.RATIO, A,
                new ShareInput(A, new BigDecimal("33.3333"), null),
                new ShareInput(B, new BigDecimal("33.3333"), null),
                new ShareInput(C, new BigDecimal("33.3334"), null));

        assertSum(result, "100000");
    }

    @Test
    void 비율_합계가_100이_아니면_거절한다() {
        assertError(ErrorCode.SHARE_RATIO_MISMATCH, () -> calc("10000", ShareType.RATIO, A,
                new ShareInput(A, new BigDecimal("50"), null), new ShareInput(B, new BigDecimal("40"), null)));
        assertError(ErrorCode.INVALID_SHARES, () -> calc("10000", ShareType.RATIO, A,
                new ShareInput(A, new BigDecimal("120"), null), new ShareInput(B, new BigDecimal("-20"), null)));
    }

    @Test
    void 금액_지정은_합계가_거래_금액과_같아야_한다() {
        List<ShareResult> ok = calc("30000", ShareType.AMOUNT, A,
                new ShareInput(A, null, new BigDecimal("20000")), new ShareInput(B, null, new BigDecimal("10000")));
        assertThat(amounts(ok)).containsExactly("20000", "10000");

        assertError(ErrorCode.SHARE_AMOUNT_MISMATCH, () -> calc("30000", ShareType.AMOUNT, A,
                new ShareInput(A, null, new BigDecimal("20000")), new ShareInput(B, null, new BigDecimal("5000"))));
        assertError(ErrorCode.INVALID_SHARES, () -> calc("30000", ShareType.AMOUNT, A,
                new ShareInput(A, null, new BigDecimal("29999.5")), new ShareInput(B, null, new BigDecimal("0.5"))));
    }

    @Test
    void 부담자가_없거나_중복되면_거절한다() {
        assertError(ErrorCode.INVALID_SHARES, () -> ShareCalculator.calculate(new BigDecimal("1000"), ShareType.EQUAL, A, List.of()));
        assertError(ErrorCode.INVALID_SHARES, () -> calc("1000", ShareType.EQUAL, A, ShareInput.of(A), ShareInput.of(A)));
    }

    @ParameterizedTest
    @CsvSource({"0", "-100", "1000.5", "1000000001"})
    void 금액은_1원_이상_10억_이하의_원_단위여야_한다(String amount) {
        assertError(ErrorCode.INVALID_AMOUNT, () -> calc(amount, ShareType.EQUAL, A, ShareInput.of(A)));
    }

    @Test
    void 소수점_0은_원_단위로_인정한다() {
        assertThat(amounts(calc("1000.00", ShareType.EQUAL, A, ShareInput.of(A)))).containsExactly("1000");
    }

    private static List<ShareResult> calc(String total, ShareType type, Long payer, ShareInput... inputs) {
        return ShareCalculator.calculate(new BigDecimal(total), type, payer, List.of(inputs));
    }

    private static List<String> amounts(List<ShareResult> results) {
        return results.stream().map(r -> r.amount().toPlainString()).toList();
    }

    private static void assertSum(List<ShareResult> results, String expected) {
        BigDecimal sum = results.stream().map(ShareResult::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(sum).isEqualByComparingTo(expected);
        assertThat(results).allSatisfy(r -> assertThat(r.amount().signum()).isNotNegative());
    }

    private static void assertError(ErrorCode code, Runnable action) {
        assertThatThrownBy(action::run).isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode()).isEqualTo(code);
    }
}
