package com.sharedledger.domain.transaction.imports.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import com.sharedledger.domain.transaction.entity.TransactionType;
import com.sharedledger.domain.transaction.entity.Visibility;
import com.sharedledger.domain.transaction.imports.entity.ImportBatch;
import com.sharedledger.domain.transaction.imports.entity.ImportSource;
import com.sharedledger.domain.transaction.imports.parser.ColumnMapping;
import com.sharedledger.domain.transaction.imports.parser.PaymentTextParser;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** 명세서 가져오기 요청·응답 (D-35, D-36) */
public final class ImportDtos {

    public static final int MAX_ROWS = 500;

    private ImportDtos() {
    }

    // ------------------------------------------------------------------ 미리보기

    /**
     * 미리보기 선택값. 열을 하나라도 지정하면 자동 인식 대신 그 열을 쓴다(날짜·내용 + 금액 또는 출금/입금).
     *
     * @param sheet     시트 번호 (없으면 열을 알아본 첫 시트)
     * @param headerRow 머리글 행 번호 (0부터, -1 = 머리글 없음)
     */
    public record PreviewOptions(Integer sheet, Integer headerRow, Integer date, Integer title, Integer amount,
                                 Integer withdrawal, Integer deposit) {

        public boolean hasManualMapping() {
            return date != null || title != null || amount != null || withdrawal != null || deposit != null;
        }

        public ColumnMapping toMapping() {
            return new ColumnMapping(headerRow == null ? -1 : headerRow, date, title, amount, withdrawal, deposit,
                    null, null);
        }
    }

    /**
     * 미리보기 행 상태.
     * READY = 가져올 행(기본 선택), DUPLICATE = 같은 날짜·금액·내용의 거래가 이미 있음(기본 제외, 선택 가능),
     * CANCELLED = 취소·환불(기본 제외, 선택 가능), IMPORTED = 이미 가져온 행(선택 불가), INVALID = 읽지 못한 행(선택 불가)
     */
    public enum RowStatus { READY, DUPLICATE, CANCELLED, IMPORTED, INVALID }

    /**
     * @param occurrence 같은 파일 안에서 날짜·금액·유형·내용이 같은 행의 순번 (0부터). 등록 요청에 그대로 돌려준다
     * @param suggestedCategoryId 전에 같은 가맹점에 고른 카테고리
     */
    public record PreviewRow(int rowNumber, LocalDate date, String title, BigDecimal amount, TransactionType type,
                             RowStatus status, String message, int occurrence, Long suggestedCategoryId) {
    }

    public record SheetRef(int index, String name) {
    }

    /** 열 고르기 화면용: 열 번호와 머리글 이름(없으면 A, B, C…) */
    public record ColumnRef(int index, String label) {
    }

    /**
     * @param mapping   쓴 열 지정 (자동 인식 실패 + 직접 지정 없음이면 null — 열을 골라 다시 요청)
     * @param autoDetected 머리글 이름으로 열을 알아냈는지
     * @param samples   열 고르기 화면에 보여 줄 앞쪽 몇 행 (원본 값, 본인에게만)
     */
    public record PreviewResponse(String fileName, List<SheetRef> sheets, int sheet, boolean autoDetected,
                                  ColumnMapping mapping, int headerRow, List<ColumnRef> columns,
                                  List<List<String>> samples, List<PreviewRow> rows) {
    }

    /** 결제 문자 붙여넣기 (D-35 3단계). 원문은 저장하지 않는다 */
    public record TextPreviewRequest(
            @NotBlank(message = "결제 문자를 붙여넣어 주세요.")
            @Size(max = PaymentTextParser.MAX_TEXT_LENGTH, message = "한 번에 20,000자까지 붙여넣을 수 있어요.")
            String text
    ) {
    }

    // ------------------------------------------------------------------ 등록

    public record CommitRow(
            @Min(1) int rowNumber,
            @NotNull LocalDate transactionDate,
            @NotBlank @Size(max = 100) String title,
            @NotNull @DecimalMin("1") BigDecimal amount,
            @NotNull TransactionType type,
            @Min(0) @Max(MAX_ROWS) int occurrence,
            Visibility visibility,
            Long categoryId
    ) {
    }

    /**
     * paymentMethodId 는 이번에 가져오는 거래 전부에 적용 (예: 이 카드).
     * source 는 FILE(명세서, 기본) 또는 TEXT(결제 문자)
     */
    public record CommitRequest(
            ImportSource source,
            @Size(max = 200) String fileName,
            Long paymentMethodId,
            @NotEmpty(message = "가져올 내역을 골라 주세요.") @Size(max = MAX_ROWS, message = "한 번에 500건까지 가져올 수 있어요.")
            List<@Valid @NotNull CommitRow> rows
    ) {
    }

    /** created = 등록한 건수, skipped = 이미 가져온 행이라 건너뛴 건수 */
    public record CommitResponse(Long batchId, int created, int skipped) {
    }

    // ------------------------------------------------------------------ 기록·되돌리기

    /** remaining = 지우지 않고 남은 거래 수, locked = 그중 정산에 포함되어 되돌릴 수 없는 수 */
    public record BatchResponse(Long id, ImportSource source, String fileName, int rowCount, long remaining,
                                long locked, Instant createdAt, Instant revertedAt) {
        public static BatchResponse of(ImportBatch b, long remaining, long locked) {
            return new BatchResponse(b.getId(), b.getSource(), b.getFileName(), b.getRowCount(), remaining, locked,
                    b.getCreatedAt(), b.getRevertedAt());
        }
    }

    /** deleted = 지운 거래 수, keptLocked = 정산에 포함되어 남긴 거래 수 */
    public record RevertResponse(int deleted, int keptLocked) {
    }
}
