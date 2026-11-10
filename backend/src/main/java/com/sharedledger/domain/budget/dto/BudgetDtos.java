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
     * categories 에 없는 기존 카테고리 예산은 삭제된다.
     */
    public record SaveRequest(
            @NotNull(message = "월을 지정해 주세요.") YearMonth month,
            @DecimalMin(value = "0", message = "예산은 0원 이상이어야 합니다.") BigDecimal total,
            @Valid @Size(max = 100) List<CategoryBudget> categories
    ) {
    }

    public record CategoryBudget(@NotNull Long categoryId,
                                 @NotNull @DecimalMin(value = "0", message = "예산은 0원 이상이어야 합니다.") BigDecimal amount) {
    }

    /**
     * 예산 1건 + 사용 현황. usageRate 는 백분율(소수 1자리, 예산 0원이면 null).
     * spent 는 통계와 같은 범위(공유 가계부 = 공유 지출만, D-03).
     */
    public record BudgetItem(Long budgetId, Long categoryId, String categoryName, String color, BigDecimal amount,
                             BigDecimal spent, BigDecimal remaining, BigDecimal usageRate, boolean exceeded) {
    }

    public record BudgetResponse(YearMonth month, BudgetItem total, List<BudgetItem> categories, BigDecimal totalSpent) {
    }
}
