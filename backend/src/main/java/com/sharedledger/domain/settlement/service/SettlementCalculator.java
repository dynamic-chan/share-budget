package com.sharedledger.domain.settlement.service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * 정산 계산 (F07, D-07). Spring 에 의존하지 않는 순수 로직이며 단위 테스트 대상이다.
 * <ol>
 *   <li>구성원별 결제액(paid) = 결제자로 낸 지출 합계, 부담액(burden) = transaction_shares 합계</li>
 *   <li>정산 잔액 balance = paid − burden (양수 = 받을 돈, 음수 = 보낼 돈). Σbalance = 0</li>
 *   <li>송금 최소화: 가장 많이 보낼 사람 → 가장 많이 받을 사람 순으로 탐욕적으로 상계 (송금 ≤ N−1 회)</li>
 * </ol>
 * 결과는 userId 순서로 정렬해 같은 입력이면 항상 같은 결과가 나온다.
 */
public final class SettlementCalculator {

    private SettlementCalculator() {
    }

    public record Share(Long userId, BigDecimal amount) {
    }

    public record Entry(Long payerId, BigDecimal amount, List<Share> shares) {
    }

    public record MemberBalance(Long userId, BigDecimal paid, BigDecimal burden, BigDecimal balance) {
    }

    public record Transfer(Long fromUserId, Long toUserId, BigDecimal amount) {
    }

    public record Result(BigDecimal total, List<MemberBalance> members, List<Transfer> transfers) {
    }

    public static Result calculate(List<Entry> entries) {
        Map<Long, BigDecimal> paid = new TreeMap<>();
        Map<Long, BigDecimal> burden = new TreeMap<>();
        BigDecimal total = BigDecimal.ZERO;

        for (Entry e : entries) {
            BigDecimal shareSum = e.shares().stream().map(Share::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
            if (shareSum.compareTo(e.amount()) != 0) {
                // DB·서비스에서 보장하는 불변식. 깨졌다면 데이터 오류이므로 정산을 진행하지 않는다
                throw new IllegalStateException("부담액 합계가 거래 금액과 다릅니다: " + e);
            }
            total = total.add(e.amount());
            paid.merge(e.payerId(), e.amount(), BigDecimal::add);
            burden.putIfAbsent(e.payerId(), BigDecimal.ZERO);
            for (Share s : e.shares()) {
                burden.merge(s.userId(), s.amount(), BigDecimal::add);
                paid.putIfAbsent(s.userId(), BigDecimal.ZERO);
            }
        }

        List<MemberBalance> members = new ArrayList<>();
        for (Map.Entry<Long, BigDecimal> p : paid.entrySet()) {
            BigDecimal b = burden.getOrDefault(p.getKey(), BigDecimal.ZERO);
            members.add(new MemberBalance(p.getKey(), p.getValue(), b, p.getValue().subtract(b)));
        }
        return new Result(total, members, minimizeTransfers(members));
    }

    /** 탐욕적 상계: 남은 잔액이 가장 큰 채무자와 채권자를 매칭 (동률은 userId 오름차순) */
    static List<Transfer> minimizeTransfers(List<MemberBalance> members) {
        List<long[]> debtors = new ArrayList<>();   // [userId, 보낼 금액(원)]
        List<long[]> creditors = new ArrayList<>(); // [userId, 받을 금액(원)]
        for (MemberBalance m : members) {
            long won = m.balance().longValueExact();
            if (won < 0) debtors.add(new long[] {m.userId(), -won});
            if (won > 0) creditors.add(new long[] {m.userId(), won});
        }

        Comparator<long[]> largestFirst = Comparator.<long[]>comparingLong(x -> -x[1]).thenComparingLong(x -> x[0]);
        List<Transfer> transfers = new ArrayList<>();
        while (!debtors.isEmpty() && !creditors.isEmpty()) {
            debtors.sort(largestFirst);
            creditors.sort(largestFirst);
            long[] debtor = debtors.get(0);
            long[] creditor = creditors.get(0);
            long amount = Math.min(debtor[1], creditor[1]);
            transfers.add(new Transfer(debtor[0], creditor[0], BigDecimal.valueOf(amount)));
            debtor[1] -= amount;
            creditor[1] -= amount;
            if (debtor[1] == 0) debtors.remove(0);
            if (creditor[1] == 0) creditors.remove(0);
        }
        return transfers;
    }
}
