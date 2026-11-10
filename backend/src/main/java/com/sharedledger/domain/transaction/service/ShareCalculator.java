package com.sharedledger.domain.transaction.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.sharedledger.domain.transaction.entity.ShareType;
import com.sharedledger.global.error.BusinessException;
import com.sharedledger.global.error.ErrorCode;
import com.sharedledger.global.util.MoneyUtils;

/**
 * 지출 부담액 계산 (D-04, D-11). Spring 에 의존하지 않는 순수 로직이며 단위 테스트 대상이다.
 * <ul>
 *   <li>EQUAL(1/N): 원 단위로 내림 분배</li>
 *   <li>RATIO: 백분율(합계 100) × 금액, 원 단위 내림</li>
 *   <li>AMOUNT: 입력 금액 그대로 (합계 = 거래 금액, 원 단위)</li>
 * </ul>
 * 내림으로 생긴 나머지는 결제자에게 더한다. 결제자가 부담자에 없으면 첫 번째 부담자에게 더한다.
 * 결과 불변식: 부담액 합계 = 거래 금액, 모든 부담액 ≥ 0.
 */
public final class ShareCalculator {

    private static final BigDecimal HUNDRED = new BigDecimal("100");

    private ShareCalculator() {
    }

    public record ShareInput(Long userId, BigDecimal ratio, BigDecimal amount) {
        public static ShareInput of(Long userId) {
            return new ShareInput(userId, null, null);
        }
    }

    /** ratio 는 RATIO 일 때만 값이 있다. */
    public record ShareResult(Long userId, BigDecimal ratio, BigDecimal amount) {
    }

    public static List<ShareResult> calculate(BigDecimal total, ShareType type, Long payerId, List<ShareInput> inputs) {
        BigDecimal amount = MoneyUtils.requireWon(total);
        validateParticipants(inputs);

        List<ShareResult> results = switch (type) {
            case EQUAL -> equal(amount, inputs);
            case RATIO -> ratio(amount, inputs);
            case AMOUNT -> fixed(amount, inputs);
        };
        return type == ShareType.AMOUNT ? results : giveRemainder(amount, payerId, results);
    }

    private static List<ShareResult> equal(BigDecimal amount, List<ShareInput> inputs) {
        BigDecimal each = amount.divide(BigDecimal.valueOf(inputs.size()), 0, RoundingMode.DOWN);
        return inputs.stream().map(i -> new ShareResult(i.userId(), null, each)).toList();
    }

    private static List<ShareResult> ratio(BigDecimal amount, List<ShareInput> inputs) {
        BigDecimal sum = BigDecimal.ZERO;
        for (ShareInput input : inputs) {
            BigDecimal r = input.ratio();
            if (r == null || r.signum() < 0 || r.compareTo(HUNDRED) > 0 || r.scale() > 4) {
                throw new BusinessException(ErrorCode.INVALID_SHARES, "비율은 0~100 사이로 입력해 주세요.");
            }
            sum = sum.add(r);
        }
        if (sum.compareTo(HUNDRED) != 0) {
            throw new BusinessException(ErrorCode.SHARE_RATIO_MISMATCH);
        }
        return inputs.stream()
                .map(i -> new ShareResult(i.userId(), i.ratio(),
                        amount.multiply(i.ratio()).divide(HUNDRED, 0, RoundingMode.DOWN)))
                .toList();
    }

    private static List<ShareResult> fixed(BigDecimal amount, List<ShareInput> inputs) {
        BigDecimal sum = BigDecimal.ZERO;
        List<ShareResult> results = new ArrayList<>();
        for (ShareInput input : inputs) {
            BigDecimal a = input.amount();
            if (a == null || a.signum() < 0 || !MoneyUtils.isWhole(a)) {
                throw new BusinessException(ErrorCode.INVALID_SHARES, "부담 금액은 0원 이상의 원 단위로 입력해 주세요.");
            }
            BigDecimal normalized = a.setScale(0, RoundingMode.UNNECESSARY);
            sum = sum.add(normalized);
            results.add(new ShareResult(input.userId(), null, normalized));
        }
        if (sum.compareTo(amount) != 0) {
            throw new BusinessException(ErrorCode.SHARE_AMOUNT_MISMATCH);
        }
        return results;
    }

    private static List<ShareResult> giveRemainder(BigDecimal amount, Long payerId, List<ShareResult> results) {
        BigDecimal allocated = results.stream().map(ShareResult::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal remainder = amount.subtract(allocated);
        if (remainder.signum() == 0) {
            return results;
        }
        int target = 0;
        for (int i = 0; i < results.size(); i++) {
            if (results.get(i).userId().equals(payerId)) {
                target = i;
                break;
            }
        }
        List<ShareResult> adjusted = new ArrayList<>(results);
        ShareResult r = adjusted.get(target);
        adjusted.set(target, new ShareResult(r.userId(), r.ratio(), r.amount().add(remainder)));
        return adjusted;
    }

    private static void validateParticipants(List<ShareInput> inputs) {
        if (inputs == null || inputs.isEmpty()) {
            throw new BusinessException(ErrorCode.INVALID_SHARES, "부담자를 한 명 이상 선택해 주세요.");
        }
        Set<Long> seen = new HashSet<>();
        for (ShareInput input : inputs) {
            if (input.userId() == null || !seen.add(input.userId())) {
                throw new BusinessException(ErrorCode.INVALID_SHARES, "부담자가 중복되었습니다.");
            }
        }
    }
}
