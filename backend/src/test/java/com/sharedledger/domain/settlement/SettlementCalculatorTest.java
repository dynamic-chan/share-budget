package com.sharedledger.domain.settlement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import org.junit.jupiter.api.Test;

import com.sharedledger.domain.settlement.service.SettlementCalculator;
import com.sharedledger.domain.settlement.service.SettlementCalculator.Entry;
import com.sharedledger.domain.settlement.service.SettlementCalculator.MemberBalance;
import com.sharedledger.domain.settlement.service.SettlementCalculator.Result;
import com.sharedledger.domain.settlement.service.SettlementCalculator.Share;
import com.sharedledger.domain.settlement.service.SettlementCalculator.Transfer;

/** 정산 계산 (F07, D-07): 잔액 = 결제 − 부담, Σ잔액 = 0, 탐욕적 상계로 송금 ≤ N−1 */
class SettlementCalculatorTest {

    private static final Long A = 1L;
    private static final Long B = 2L;
    private static final Long C = 3L;

    @Test
    void 한_명이_모두_결제하면_나머지가_그_사람에게_보낸다() {
        Result r = SettlementCalculator.calculate(List.of(entry(A, 30_000, share(A, 10_000), share(B, 10_000), share(C, 10_000))));

        assertThat(balance(r, A)).isEqualByComparingTo("20000");
        assertThat(balance(r, B)).isEqualByComparingTo("-10000");
        assertThat(r.transfers()).containsExactly(
                new Transfer(B, A, new BigDecimal("10000")), new Transfer(C, A, new BigDecimal("10000")));
        assertThat(r.total()).isEqualByComparingTo("30000");
    }

    @Test
    void 서로_결제한_금액은_상계되어_송금이_줄어든다() {
        Result r = SettlementCalculator.calculate(List.of(
                entry(A, 60_000, share(A, 20_000), share(B, 20_000), share(C, 20_000)),
                entry(B, 30_000, share(A, 10_000), share(B, 10_000), share(C, 10_000))));

        assertThat(balance(r, A)).isEqualByComparingTo("30000");
        assertThat(balance(r, B)).isEqualByComparingTo("0");
        assertThat(balance(r, C)).isEqualByComparingTo("-30000");
        assertThat(r.transfers()).containsExactly(new Transfer(C, A, new BigDecimal("30000")));
    }

    @Test
    void 결제자가_부담하지_않는_지출도_계산한다() {
        Result r = SettlementCalculator.calculate(List.of(entry(A, 20_000, share(B, 10_000), share(C, 10_000))));

        assertThat(r.members()).extracting(MemberBalance::userId).containsExactly(A, B, C);
        assertThat(balance(r, A)).isEqualByComparingTo("20000");
        assertThat(r.transfers()).hasSize(2);
    }

    @Test
    void 대상이_없으면_송금도_없다() {
        Result r = SettlementCalculator.calculate(List.of());
        assertThat(r.members()).isEmpty();
        assertThat(r.transfers()).isEmpty();
        assertThat(r.total()).isEqualByComparingTo("0");
    }

    @Test
    void 부담액_합계가_금액과_다르면_계산하지_않는다() {
        assertThatThrownBy(() -> SettlementCalculator.calculate(List.of(entry(A, 10_000, share(A, 4_000), share(B, 4_000)))))
                .isInstanceOf(IllegalStateException.class);
    }

    /** 무작위 500 케이스: Σ잔액 = 0, 송금 ≤ N−1, 송금 후 모든 잔액이 0 */
    @Test
    void 무작위_입력에서도_불변식이_성립한다() {
        Random random = new Random(42);
        for (int round = 0; round < 500; round++) {
            int people = 2 + random.nextInt(5);
            List<Entry> entries = new ArrayList<>();
            for (int i = 0; i < 1 + random.nextInt(12); i++) {
                long amount = 1 + random.nextInt(200_000);
                long payer = 1 + random.nextInt(people);
                entries.add(randomSplit(random, payer, amount, people));
            }
            Result r = SettlementCalculator.calculate(entries);

            BigDecimal sum = r.members().stream().map(MemberBalance::balance).reduce(BigDecimal.ZERO, BigDecimal::add);
            assertThat(sum).isEqualByComparingTo("0");
            assertThat(r.transfers().size()).isLessThanOrEqualTo(Math.max(0, r.members().size() - 1));

            Map<Long, BigDecimal> remaining = new HashMap<>();
            r.members().forEach(m -> remaining.put(m.userId(), m.balance()));
            for (Transfer t : r.transfers()) {
                assertThat(t.amount().signum()).isPositive();
                remaining.merge(t.fromUserId(), t.amount(), BigDecimal::add);
                remaining.merge(t.toUserId(), t.amount().negate(), BigDecimal::add);
            }
            assertThat(remaining.values()).allSatisfy(v -> assertThat(v).isEqualByComparingTo("0"));
        }
    }

    private static Entry randomSplit(Random random, long payer, long amount, int people) {
        List<Share> shares = new ArrayList<>();
        long left = amount;
        for (long user = 1; user <= people; user++) {
            long part = user == people ? left : (long) (left * random.nextDouble());
            shares.add(share(user, part));
            left -= part;
        }
        return new Entry(payer, BigDecimal.valueOf(amount), shares);
    }

    private static Entry entry(Long payer, long amount, Share... shares) {
        return new Entry(payer, BigDecimal.valueOf(amount), List.of(shares));
    }

    private static Share share(Long user, long amount) {
        return new Share(user, BigDecimal.valueOf(amount));
    }

    private static BigDecimal balance(Result r, Long userId) {
        return r.members().stream().filter(m -> m.userId().equals(userId)).findFirst().orElseThrow().balance();
    }
}
