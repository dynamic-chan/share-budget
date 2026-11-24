package com.sharedledger.domain.statistics.controller;

import java.time.YearMonth;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.sharedledger.domain.statistics.dto.StatisticsDtos.CategoryResponse;
import com.sharedledger.domain.statistics.dto.StatisticsDtos.MemberResponse;
import com.sharedledger.domain.statistics.dto.StatisticsDtos.MonthlyResponse;
import com.sharedledger.domain.statistics.dto.StatisticsDtos.YearlyResponse;
import com.sharedledger.domain.statistics.service.StatisticsService;
import com.sharedledger.domain.transaction.entity.TransactionType;
import com.sharedledger.global.response.ApiResponse;
import com.sharedledger.global.security.AuthUser;
import com.sharedledger.global.security.CurrentUser;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;

@Tag(name = "Statistics", description = "통계 — 공유 가계부는 공유(BOOK) 거래만 집계 (D-03). includeMyPrivate=true 면 요청자 본인의 나만 보기 거래 포함 (D-42)")
@RestController
@RequestMapping("/api/v1/books/{bookId}/stats")
@RequiredArgsConstructor
public class StatisticsController {

    private final StatisticsService statisticsService;

    @Operation(summary = "월별 수입·지출 + 전월 대비 증감액·증감률")
    @GetMapping("/monthly")
    public ApiResponse<MonthlyResponse> monthly(@CurrentUser AuthUser me, @PathVariable Long bookId,
                                                @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM") YearMonth month,
                                                @RequestParam(defaultValue = "false") boolean includeMyPrivate) {
        return ApiResponse.ok(statisticsService.monthly(bookId, me.id(), month, includeMyPrivate));
    }

    @Operation(summary = "카테고리별 합계·비율", description = "type 기본 EXPENSE")
    @GetMapping("/categories")
    public ApiResponse<CategoryResponse> categories(@CurrentUser AuthUser me, @PathVariable Long bookId,
                                                    @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM") YearMonth month,
                                                    @RequestParam(required = false) TransactionType type,
                                                    @RequestParam(defaultValue = "false") boolean includeMyPrivate) {
        return ApiResponse.ok(statisticsService.categories(bookId, me.id(), month, type, includeMyPrivate));
    }

    @Operation(summary = "구성원별 결제액·부담액", description = "항상 공유(BOOK) 거래만 (includeMyPrivate 없음)")
    @GetMapping("/members")
    public ApiResponse<MemberResponse> members(@CurrentUser AuthUser me, @PathVariable Long bookId,
                                               @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM") YearMonth month) {
        return ApiResponse.ok(statisticsService.members(bookId, me.id(), month));
    }

    @Operation(summary = "연간 월별 추이")
    @GetMapping("/yearly")
    public ApiResponse<YearlyResponse> yearly(@CurrentUser AuthUser me, @PathVariable Long bookId,
                                              @RequestParam(required = false) @Min(1900) @Max(2999) Integer year,
                                              @RequestParam(defaultValue = "false") boolean includeMyPrivate) {
        return ApiResponse.ok(statisticsService.yearly(bookId, me.id(), year, includeMyPrivate));
    }
}
