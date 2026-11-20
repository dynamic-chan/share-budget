package com.sharedledger.domain.budget.dto;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public final class BudgetDtos {

    private BudgetDtos() {
    }

    /**
     * 한 달 예산 일괄 저장 (upsert). total = 월 전체 예산(없으면 null),
     * categories·members 에 없는 기존 예산은 삭제된다. 모두 비우면 "이 달부터 예산 없음" (D-41).
     * 저장한 달부터 다음에 직접 정한 달 전까지 이 예산이 이어진다.
     */
    public record SaveRequest(
            @NotNull(message = "월을 지정해 주세요.") YearMonth month,
            @DecimalMin(value = "0", message = "예산은 0원 이상이어야 합니다.") BigDecimal total,
            @Valid @Size(max = 100) List<CategoryBudget> categories,
            @Valid @Size(max = 50) List<MemberBudget> members
    ) {
    }

    public record CategoryBudget(@NotNull Long categoryId,
                                 @NotNull @DecimalMin(value = "0", message = "예산은 0원 이상이어야 합니다.") BigDecimal amount) {
    }

    /** 구성원별 예산 (공유 가계부, 그 구성원의 한 달 부담액 기준) */
    public record MemberBudget(@NotNull Long userId,
                               @NotNull @DecimalMin(value = "0", message = "예산은 0원 이상이어야 합니다.") BigDecimal amount) {
    }

    /**
     * 최상위 카테고리 예산의 세부 항목별 사용액 (D-41). 세부 항목 없이 상위로만 기록한 금액은
     * categoryId = 상위 id, name = "세부 미지정".
     */
    public record SpentPart(Long categoryId, String name, BigDecimal spent, long count) {
    }

    /**
     * 예산 1건 + 사용 현황. usageRate 는 백분율(소수 1자리, 예산 0원이면 null).
     * spent 는 통계와 같은 범위(공유 가계부 = 공유 지출만, D-03). 구성원별 예산은 그 구성원의 부담액.
     * parentId 는 세부 항목 예산일 때 상위 카테고리. breakdown 은 세부 항목 지출이 있는 최상위 카테고리 예산에만 채워진다.
     */
    public record BudgetItem(Long budgetId, Long categoryId, Long parentId, String categoryName, String color,
                             Long memberId, String memberName, BigDecimal amount,
                             BigDecimal spent, BigDecimal remaining, BigDecimal usageRate, boolean exceeded,
                             List<SpentPart> breakdown) {
    }

    /**
     * 한 달 예산. sourceMonth = 적용 중인 예산을 정한 달(없으면 null), inherited = 이전 달 예산을 이어받는 중.
     * sourceMonth == month 인데 항목이 모두 비었으면 "이 달부터 예산 없음".
     */
    public record BudgetResponse(YearMonth month, YearMonth sourceMonth, boolean inherited, BudgetItem total,
                                 List<BudgetItem> categories, List<BudgetItem> members, BigDecimal totalSpent) {
    }
}
