package com.sharedledger.domain.settlement.controller;

import java.time.LocalDate;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.sharedledger.domain.settlement.dto.SettlementDtos.CancelRequest;
import com.sharedledger.domain.settlement.dto.SettlementDtos.CreateRequest;
import com.sharedledger.domain.settlement.dto.SettlementDtos.DetailResponse;
import com.sharedledger.domain.settlement.dto.SettlementDtos.PreviewResponse;
import com.sharedledger.domain.settlement.dto.SettlementDtos.SummaryResponse;
import com.sharedledger.domain.settlement.service.SettlementService;
import com.sharedledger.global.response.ApiResponse;
import com.sharedledger.global.response.PageResponse;
import com.sharedledger.global.security.AuthUser;
import com.sharedledger.global.security.CurrentUser;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@Tag(name = "Settlements", description = "정산 — 공유 가계부의 미정산 공유 지출 대상")
@RestController
@RequestMapping("/api/v1/books/{bookId}/settlements")
@RequiredArgsConstructor
public class SettlementController {

    private final SettlementService settlementService;

    @Operation(summary = "정산 미리보기", description = "저장하지 않고 계산만 한다")
    @GetMapping("/preview")
    public ApiResponse<PreviewResponse> preview(@CurrentUser AuthUser me, @PathVariable Long bookId,
                                                @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                                @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ApiResponse.ok(settlementService.preview(bookId, me.id(), from, to));
    }

    @Operation(summary = "정산 요청", description = "포함된 거래는 정산이 취소될 때까지 수정·삭제가 잠긴다")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<DetailResponse> create(@CurrentUser AuthUser me, @PathVariable Long bookId,
                                              @Valid @RequestBody CreateRequest request) {
        return ApiResponse.ok(settlementService.create(bookId, me.id(), request));
    }

    @Operation(summary = "정산 이력")
    @GetMapping
    public ApiResponse<PageResponse<SummaryResponse>> list(@CurrentUser AuthUser me, @PathVariable Long bookId,
                                                           @RequestParam(defaultValue = "0") int page,
                                                           @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(settlementService.list(bookId, me.id(), page, size));
    }

    @Operation(summary = "정산 상세", description = "구성원별 잔액, 송금 항목, 정산 시점 거래 스냅샷")
    @GetMapping("/{settlementId}")
    public ApiResponse<DetailResponse> get(@CurrentUser AuthUser me, @PathVariable Long bookId, @PathVariable Long settlementId) {
        return ApiResponse.ok(settlementService.get(bookId, settlementId, me.id()));
    }

    @Operation(summary = "정산 완료 (요청자·ADMIN)")
    @PostMapping("/{settlementId}/complete")
    public ApiResponse<DetailResponse> complete(@CurrentUser AuthUser me, @PathVariable Long bookId, @PathVariable Long settlementId) {
        return ApiResponse.ok(settlementService.complete(bookId, settlementId, me.id()));
    }

    @Operation(summary = "정산 취소 (요청자·ADMIN)", description = "거래 잠금 해제, 기록은 보존")
    @PostMapping("/{settlementId}/cancel")
    public ApiResponse<DetailResponse> cancel(@CurrentUser AuthUser me, @PathVariable Long bookId, @PathVariable Long settlementId,
                                              @Valid @RequestBody(required = false) CancelRequest request) {
        return ApiResponse.ok(settlementService.cancel(bookId, settlementId, me.id(), request == null ? null : request.reason()));
    }
}
