package com.sharedledger.domain.budget.controller;

import java.time.YearMonth;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.sharedledger.domain.budget.dto.BudgetDtos.BudgetResponse;
import com.sharedledger.domain.budget.dto.BudgetDtos.SaveRequest;
import com.sharedledger.domain.budget.service.BudgetService;
import com.sharedledger.global.response.ApiResponse;
import com.sharedledger.global.security.AuthUser;
import com.sharedledger.global.security.CurrentUser;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@Tag(name = "Budgets", description = "월·카테고리·구성원 예산")
@RestController
@RequestMapping("/api/v1/books/{bookId}/budgets")
@RequiredArgsConstructor
public class BudgetController {

    private final BudgetService budgetService;

    @Operation(summary = "월 예산 + 사용 현황", description = "사용액·잔여·사용률·초과 여부")
    @GetMapping
    public ApiResponse<BudgetResponse> get(@CurrentUser AuthUser me, @PathVariable Long bookId,
                                           @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM") YearMonth month) {
        return ApiResponse.ok(budgetService.get(bookId, me.id(), month));
    }

    @Operation(summary = "월 예산 일괄 저장 (ADMIN)",
            description = "요청에 없는 카테고리·구성원 예산은 삭제, total=null 이면 월 전체 예산 삭제. 모두 비우면 이 달부터 예산 없음. 다음에 정한 달 전까지 이어진다")
    @PutMapping
    public ApiResponse<BudgetResponse> save(@CurrentUser AuthUser me, @PathVariable Long bookId,
                                            @Valid @RequestBody SaveRequest request) {
        return ApiResponse.ok(budgetService.save(bookId, me.id(), request));
    }

    @Operation(summary = "이전 달 예산 복사 (ADMIN)", description = "대상 월에 예산이 있으면 409")
    @PostMapping("/copy")
    public ApiResponse<BudgetResponse> copy(@CurrentUser AuthUser me, @PathVariable Long bookId,
                                            @RequestParam @DateTimeFormat(pattern = "yyyy-MM") YearMonth from,
                                            @RequestParam @DateTimeFormat(pattern = "yyyy-MM") YearMonth to) {
        return ApiResponse.ok(budgetService.copy(bookId, me.id(), from, to));
    }

    @Operation(summary = "이 달 예산 설정 지우기 (ADMIN)", description = "이 달에 직접 정한 예산을 지우고 이전에 정한 달의 예산을 다시 이어받는다")
    @DeleteMapping
    public ApiResponse<BudgetResponse> reset(@CurrentUser AuthUser me, @PathVariable Long bookId,
                                             @RequestParam @DateTimeFormat(pattern = "yyyy-MM") YearMonth month) {
        return ApiResponse.ok(budgetService.reset(bookId, me.id(), month));
    }

    @Operation(summary = "예산 삭제 (ADMIN)")
    @DeleteMapping("/{budgetId}")
    public ApiResponse<Void> delete(@CurrentUser AuthUser me, @PathVariable Long bookId, @PathVariable Long budgetId) {
        budgetService.delete(bookId, budgetId, me.id());
        return ApiResponse.ok();
    }
}
