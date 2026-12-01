package com.sharedledger.domain.transaction.controller;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.sharedledger.domain.transaction.dto.TransactionDtos.CalendarResponse;
import com.sharedledger.domain.transaction.dto.TransactionDtos.SaveRequest;
import com.sharedledger.domain.transaction.dto.TransactionDtos.SearchCondition;
import com.sharedledger.domain.transaction.dto.TransactionDtos.ListTotals;
import com.sharedledger.domain.transaction.dto.TransactionDtos.SummaryResponse;
import com.sharedledger.domain.transaction.dto.TransactionDtos.TransactionListItem;
import com.sharedledger.domain.transaction.dto.TransactionDtos.TransactionResponse;
import com.sharedledger.domain.transaction.dto.TransactionDtos.VisibilityChangeRequest;
import com.sharedledger.domain.transaction.dto.TransactionDtos.VisibilityChangeResponse;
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

    @Operation(summary = "거래 목록 조건의 건수·합계", description = "목록과 같은 조건(page·size 제외). 남의 PRIVATE 거래는 포함되지 않는다")
    @GetMapping("/transactions/totals")
    public ApiResponse<ListTotals> listTotals(
            @CurrentUser AuthUser me, @PathVariable Long bookId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) TransactionType type,
            @RequestParam(required = false) Visibility visibility,
            @RequestParam(required = false) List<Long> categoryIds,
            @RequestParam(required = false) Long memberId,
            @RequestParam(required = false) String keyword) {
        SearchCondition condition = new SearchCondition(from, to, type, visibility, categoryIds, memberId, keyword);
        return ApiResponse.ok(transactionService.listTotals(bookId, me.id(), condition));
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

    @Operation(summary = "공개 범위 일괄 변경 (D-46)",
            description = "공유 가계부만. 내가 쓴, 정산에 묶이지 않은 거래 최대 100건. 하나라도 안 되면 아무것도 바꾸지 않는다. "
                    + "함께 보기 지출은 결제자 나·구성원 전원 1/N")
    @PatchMapping("/transactions/visibility")
    public ApiResponse<VisibilityChangeResponse> changeVisibility(@CurrentUser AuthUser me, @PathVariable Long bookId,
                                                                  @Valid @RequestBody VisibilityChangeRequest request) {
        return ApiResponse.ok(transactionService.changeVisibility(bookId, me.id(), request));
    }

    @Operation(summary = "거래 삭제 (소프트)")
    @DeleteMapping("/transactions/{transactionId}")
    public ApiResponse<Void> delete(@CurrentUser AuthUser me, @PathVariable Long bookId,
                                    @PathVariable Long transactionId) {
        transactionService.delete(bookId, transactionId, me.id());
        return ApiResponse.ok();
    }

    @Operation(summary = "월별 달력", description = "일자별 수입·지출 합계 + 월 합계. month 미지정 시 이번 달 (YYYY-MM)")
    @GetMapping("/calendar")
    public ApiResponse<CalendarResponse> calendar(@CurrentUser AuthUser me, @PathVariable Long bookId,
                                                  @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM") YearMonth month,
                                                  @RequestParam(defaultValue = "true") boolean includeMyPrivate) {
        return ApiResponse.ok(transactionService.calendar(bookId, me.id(), month, includeMyPrivate));
    }

    @Operation(summary = "기간 합계")
    @GetMapping("/summary")
    public ApiResponse<SummaryResponse> summary(@CurrentUser AuthUser me, @PathVariable Long bookId,
                                                @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                                @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ApiResponse.ok(transactionService.summary(bookId, me.id(), from, to));
    }
}
