package com.sharedledger.domain.dashboard.controller;

import java.time.YearMonth;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.sharedledger.domain.book.entity.BookType;
import com.sharedledger.domain.dashboard.dto.DashboardResponse;
import com.sharedledger.domain.dashboard.service.DashboardService;
import com.sharedledger.global.response.ApiResponse;
import com.sharedledger.global.security.AuthUser;
import com.sharedledger.global.security.CurrentUser;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

@Tag(name = "Dashboard", description = "통합 대시보드 (개인·공유 분리, 합산 잔액 없음)")
@RestController
@RequiredArgsConstructor
public class DashboardController {

    private final DashboardService dashboardService;

    @Operation(summary = "통합 대시보드", description = "개인 가계부 요약, 공유 가계부별 카드, 최근 거래. bookType 을 주면 최근 거래를 그 유형의 가계부로만 좁힌다")
    @GetMapping("/api/v1/dashboard")
    public ApiResponse<DashboardResponse> dashboard(@CurrentUser AuthUser me,
                                                    @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM") YearMonth month,
                                                    @RequestParam(required = false) BookType bookType) {
        return ApiResponse.ok(dashboardService.get(me.id(), month, bookType));
    }
}
