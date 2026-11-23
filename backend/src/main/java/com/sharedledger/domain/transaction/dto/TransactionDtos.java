package com.sharedledger.domain.transaction.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

import com.sharedledger.domain.category.entity.Category;
import com.sharedledger.domain.paymentmethod.entity.PaymentMethod;
import com.sharedledger.domain.paymentmethod.entity.PaymentMethodKind;
import com.sharedledger.domain.transaction.entity.ShareType;
import com.sharedledger.domain.transaction.entity.Transaction;
import com.sharedledger.domain.transaction.entity.TransactionShare;
import com.sharedledger.domain.transaction.entity.TransactionType;
import com.sharedledger.domain.transaction.entity.Visibility;
import com.sharedledger.domain.user.entity.User;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** 거래 요청·응답 DTO 모음 */
public final class TransactionDtos {

    private TransactionDtos() {
    }

    // ------------------------------------------------------------------ 요청

    /**
     * 거래 등록·수정.
     * <ul>
     *   <li>visibility 생략 시 BOOK. 개인 가계부는 항상 PRIVATE 로 저장된다 (D-02)</li>
     *   <li>payerId 생략 시 작성자. PRIVATE 이면 무시하고 작성자로 고정 (D-03)</li>
     *   <li>지출의 shares 생략 시 활성 구성원 전원 1/N. 수입은 shareType·shares 무시</li>
     *   <li>version: 수정 시 필수 (낙관적 락)</li>
     * </ul>
     */
    public record SaveRequest(
            @NotNull(message = "수입/지출을 선택해 주세요.") TransactionType type,
            Visibility visibility,
            @NotBlank(message = "거래명을 입력해 주세요.") @Size(max = 100, message = "거래명은 100자 이하로 입력해 주세요.") String title,
            @NotNull(message = "금액을 입력해 주세요.") @DecimalMin(value = "1", message = "금액은 1원 이상이어야 합니다.") BigDecimal amount,
            @NotNull(message = "날짜를 입력해 주세요.") LocalDate transactionDate,
            Long categoryId,
            Long paymentMethodId,
            Long payerId,
            ShareType shareType,
            @Valid @Size(max = 50) List<ShareRequest> shares,
            @Size(max = 500, message = "메모는 500자 이하로 입력해 주세요.") String memo,
            Long version
    ) {
    }

    /**
     * 여러 거래의 공개 범위를 한꺼번에 바꾼다 (D-46, 공유 가계부만).
     * 내가 쓴, 정산에 묶이지 않은 거래만 바꿀 수 있고 하나라도 안 되면 아무것도 바꾸지 않는다.
     * 함께 보기 지출은 결제자 = 나, 활성 구성원 전원 1/N. 나만 보기는 결제자·부담자 = 나.
     */
    public record VisibilityChangeRequest(
            @NotEmpty(message = "거래를 골라 주세요.") @Size(max = 100, message = "한 번에 100건까지 바꿀 수 있어요.")
            List<@NotNull Long> transactionIds,
            @NotNull(message = "공개 범위를 골라 주세요.") Visibility visibility
    ) {
    }

    /** RATIO 면 ratio(백분율), AMOUNT 면 amount 를 채운다. EQUAL 은 userId 만. */
    public record ShareRequest(@NotNull Long userId, BigDecimal ratio, BigDecimal amount) {
    }

    // ------------------------------------------------------------------ 응답

    /** 세부 항목(D-40)이면 parentId·parentName 이 있고 color 는 상위 색을 따른다 */
    public record CategoryRef(Long id, String name, String icon, String color, Long parentId, String parentName) {
        static CategoryRef of(Category c) {
            return c == null ? null : new CategoryRef(c.getId(), c.getName(), c.getIcon(), c.displayColor(),
                    c.isChild() ? c.getParent().getId() : null, c.isChild() ? c.getParent().getName() : null);
        }
    }

    public record PaymentMethodRef(Long id, String name, PaymentMethodKind kind) {
        static PaymentMethodRef of(PaymentMethod p) {
            return p == null ? null : new PaymentMethodRef(p.getId(), p.getName(), p.getKind());
        }
    }

    public record UserRef(Long userId, String nickname) {
        static UserRef of(User u) {
            return new UserRef(u.getId(), u.getNickname());
        }
    }

    public record ShareResponse(Long userId, String nickname, BigDecimal ratio, BigDecimal amount) {
        static ShareResponse of(TransactionShare s) {
            return new ShareResponse(s.getUser().getId(), s.getUser().getNickname(), s.getShareRatio(), s.getShareAmount());
        }
    }

    /** 거래 상세. editable = 요청자가 수정·삭제할 수 있는지 (작성자 또는 BOOK 거래의 ADMIN, 정산 잠금 아님) */
    public record TransactionResponse(
            Long id, Long bookId, TransactionType type, Visibility visibility, String title, BigDecimal amount,
            LocalDate transactionDate, CategoryRef category, PaymentMethodRef paymentMethod, UserRef payer, UserRef author,
            ShareType shareType, List<ShareResponse> shares, String memo, boolean locked, boolean editable,
            boolean imported, Long version, Instant createdAt, Instant updatedAt
    ) {
        public static TransactionResponse of(Transaction t, boolean editable) {
            return new TransactionResponse(t.getId(), t.getBook().getId(), t.getType(), t.getVisibility(), t.getTitle(),
                    t.getAmount(), t.getTransactionDate(), CategoryRef.of(t.getCategory()),
                    PaymentMethodRef.of(t.getPaymentMethod()), UserRef.of(t.getPayer()), UserRef.of(t.getAuthor()),
                    t.getShareType(), t.getShares().stream().map(ShareResponse::of).toList(), t.getMemo(),
                    t.isLocked(), editable, t.isImported(), t.getVersion(), t.getCreatedAt(), t.getUpdatedAt());
        }
    }

    /** 공개 범위 일괄 변경 결과. unchanged = 이미 그 공개 범위였던 거래 수 */
    public record VisibilityChangeResponse(int changed, int unchanged) {
    }

    /** 목록 항목 (부담 내역 제외). mine = 내가 작성한 거래, imported = 명세서·문자에서 가져온 거래 */
    public record TransactionListItem(
            Long id, TransactionType type, Visibility visibility, String title, BigDecimal amount,
            LocalDate transactionDate, CategoryRef category, String payerNickname, String paymentMethodName,
            boolean mine, boolean locked, boolean imported
    ) {
        public static TransactionListItem of(Transaction t, Long currentUserId) {
            return new TransactionListItem(t.getId(), t.getType(), t.getVisibility(), t.getTitle(), t.getAmount(),
                    t.getTransactionDate(), CategoryRef.of(t.getCategory()), t.getPayer().getNickname(),
                    t.getPaymentMethod() == null ? null : t.getPaymentMethod().getName(),
                    t.getAuthor().getId().equals(currentUserId), t.isLocked(), t.isImported());
        }
    }

    /** 목록 조회 조건 */
    public record SearchCondition(
            LocalDate from, LocalDate to, TransactionType type, Visibility visibility,
            List<Long> categoryIds, Long memberId, String keyword
    ) {
    }

    public record DailySum(LocalDate date, BigDecimal income, BigDecimal expense) {
    }

    /**
     * 월별 달력: 일자별 합계 + 월 합계 (요청자가 볼 수 있는 거래 = 공유 + 내 PRIVATE). net = 수입 − 지출 (이 가계부 안에서만의 합계).
     * privateIncome/Expense = 그중 내 PRIVATE 거래 금액 — 통계·대시보드에는 빠진다는 안내용 (공유 가계부만, 개인은 0)
     */
    public record CalendarResponse(YearMonth month, List<DailySum> days, BigDecimal income, BigDecimal expense,
                                   BigDecimal net, BigDecimal privateIncome, BigDecimal privateExpense) {
    }

    public record SummaryResponse(LocalDate from, LocalDate to, BigDecimal income, BigDecimal expense, BigDecimal net) {
    }

    /** 목록 조건에 맞는 거래의 건수·합계 (통계에서 카테고리를 눌러 들어온 목록 등) */
    public record ListTotals(long count, BigDecimal income, BigDecimal expense) {
    }
}
