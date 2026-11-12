package com.sharedledger.domain.transaction.controller;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.sharedledger.domain.transaction.dto.TransactionDtos.CalendarResponse;
import com.sharedledger.domain.transaction.dto.TransactionDtos.MoveResult;
import com.sharedledger.domain.transaction.dto.TransactionDtos.PrivateSummary;
import com.sharedledger.domain.transaction.dto.TransactionDtos.SaveRequest;
import com.sharedledger.domain.transaction.dto.TransactionDtos.SearchCondition;
import com.sharedledger.domain.transaction.dto.TransactionDtos.SummaryResponse;
import com.sharedledger.domain.transaction.dto.TransactionDtos.TransactionListItem;
import com.sharedledger.domain.transaction.dto.TransactionDtos.TransactionResponse;
import com.sharedledger.domain.transaction.entity.TransactionType;
import com.sharedledger.domain.transaction.entity.Visibility;
import com.sharedledger.domain.transaction.service.TransactionService;
import com.sharedledger.global.response.ApiResponse;
import com.sharedledger.global.response.PageResponse;
import com.sharedledger.global.security.AuthUser;
import com.sharedledger.global.security.CurrentUser;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@Tag(name = "Transactions", description = "수입·지출")
@RestController
@RequestMapping("/api/v1/books/{bookId}")
@RequiredArgsConstructor
public class TransactionController {

    private final TransactionService transactionService;

    @Operation(summary = "거래 목록", description = "기간 미지정 시 이번 달. 남의 PRIVATE 거래는 포함되지 않는다. memberId = 결제자")
    @GetMapping("/transactions")
    public ApiResponse<PageResponse<TransactionListItem>> list(
            @CurrentUser AuthUser me, @PathVariable Long bookId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) TransactionType type,
            @RequestParam(required = false) Visibility visibility,
            @RequestParam(required = false) List<Long> categoryIds,
            @RequestParam(required = false) Long memberId,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "30") int size) {
        SearchCondition condition = new SearchCondition(from, to, type, visibility, categoryIds, memberId, keyword);
        return ApiResponse.ok(transactionService.list(bookId, me.id(), condition, page, size));
    }

    @Operation(summary = "거래 등록")
    @PostMapping("/transactions")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<TransactionResponse> create(@CurrentUser AuthUser me, @PathVariable Long bookId,
                                                   @Valid @RequestBody SaveRequest request) {
        return ApiResponse.ok(transactionService.create(bookId, me.id(), request));
    }

    @Operation(summary = "거래 상세", description = "남의 PRIVATE 거래는 404")
    @GetMapping("/transactions/{transactionId}")
    public ApiResponse<TransactionResponse> get(@CurrentUser AuthUser me, @PathVariable Long bookId,
                                                @PathVariable Long transactionId) {
        return ApiResponse.ok(transactionService.get(bookId, transactionId, me.id()));
    }

    @Operation(summary = "거래 수정", description = "작성자 또는 BOOK 거래의 관리자. version 필수. 정산 포함 거래는 409")
    @PutMapping("/transactions/{transactionId}")
    public ApiResponse<TransactionResponse> update(@CurrentUser AuthUser me, @PathVariable Long bookId,
                                                   @PathVariable Long transactionId,
                                                   @Valid @RequestBody SaveRequest request) {
        return ApiResponse.ok(transactionService.update(bookId, transactionId, me.id(), request));
    }

    @Operation(summary = "거래 삭제 (소프트)")
    @DeleteMapping("/transactions/{transactionId}")
    public ApiResponse<Void> delete(@CurrentUser AuthUser me, @PathVariable Long bookId,
                                    @PathVariable Long transactionId) {
        transactionService.delete(bookId, transactionId, me.id());
        return ApiResponse.ok();
    }

    @Operation(summary = "내 나만 보기 거래 건수", description = "이 공유 가계부에 남아 있는 내 PRIVATE 거래 수 (정리 안내용, D-34)")
    @GetMapping("/transactions/private-summary")
    public ApiResponse<PrivateSummary> privateSummary(@CurrentUser AuthUser me, @PathVariable Long bookId) {
        return ApiResponse.ok(transactionService.privateSummary(bookId, me.id()));
    }

    @Operation(summary = "개인 가계부로 옮기기", description = "공유 가계부의 내 나만 보기 거래 한 건을 개인 가계부로 옮긴다 (D-34). 남의 거래 404, 공개 거래 400")
    @PostMapping("/transactions/{transactionId}/move-to-personal")
    public ApiResponse<TransactionResponse> moveToPersonal(@CurrentUser AuthUser me, @PathVariable Long bookId,
                                                           @PathVariable Long transactionId) {
        return ApiResponse.ok(transactionService.moveToPersonal(bookId, transactionId, me.id()));
    }

    @Operation(summary = "나만 보기 거래 모두 개인 가계부로", description = "이 공유 가계부의 내 PRIVATE 거래를 모두 개인 가계부로 옮긴다 (D-34)")
    @PostMapping("/transactions/move-to-personal")
    public ApiResponse<MoveResult> moveAllToPersonal(@CurrentUser AuthUser me, @PathVariable Long bookId) {
        return ApiResponse.ok(transactionService.moveAllToPersonal(bookId, me.id()));
    }

    @Operation(summary = "월별 달력", description = "일자별 수입·지출 합계 + 월 합계. month 미지정 시 이번 달 (YYYY-MM)")
    @GetMapping("/calendar")
    public ApiResponse<CalendarResponse> calendar(@CurrentUser AuthUser me, @PathVariable Long bookId,
                                                  @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM") YearMonth month) {
        return ApiResponse.ok(transactionService.calendar(bookId, me.id(), month));
    }

    @Operation(summary = "기간 합계")
    @GetMapping("/summary")
    public ApiResponse<SummaryResponse> summary(@CurrentUser AuthUser me, @PathVariable Long bookId,
                                                @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                                @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ApiResponse.ok(transactionService.summary(bookId, me.id(), from, to));
    }
}
