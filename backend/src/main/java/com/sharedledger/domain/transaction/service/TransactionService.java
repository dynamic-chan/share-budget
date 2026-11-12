package com.sharedledger.domain.transaction.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.sharedledger.domain.audit.service.AuditLogService;
import com.sharedledger.domain.book.entity.Book;
import com.sharedledger.domain.book.entity.BookMember;
import com.sharedledger.domain.book.repository.BookMemberRepository;
import com.sharedledger.domain.book.service.BookAccessService;
import com.sharedledger.domain.category.entity.Category;
import com.sharedledger.domain.category.service.CategoryService;
import com.sharedledger.domain.paymentmethod.entity.PaymentMethod;
import com.sharedledger.domain.paymentmethod.service.PaymentMethodService;
import com.sharedledger.domain.statistics.repository.StatisticsRepository;
import com.sharedledger.domain.statistics.repository.StatisticsRepository.BookTypeSum;
import com.sharedledger.domain.transaction.dto.TransactionDtos.CalendarResponse;
import com.sharedledger.domain.transaction.dto.TransactionDtos.DailySum;
import com.sharedledger.domain.transaction.dto.TransactionDtos.MoveResult;
import com.sharedledger.domain.transaction.dto.TransactionDtos.PrivateSummary;
import com.sharedledger.domain.transaction.dto.TransactionDtos.SaveRequest;
import com.sharedledger.domain.transaction.dto.TransactionDtos.SearchCondition;
import com.sharedledger.domain.transaction.dto.TransactionDtos.SummaryResponse;
import com.sharedledger.domain.transaction.dto.TransactionDtos.TransactionListItem;
import com.sharedledger.domain.transaction.dto.TransactionDtos.TransactionResponse;
import com.sharedledger.domain.transaction.entity.ShareType;
import com.sharedledger.domain.transaction.entity.Transaction;
import com.sharedledger.domain.transaction.entity.TransactionType;
import com.sharedledger.domain.transaction.entity.Visibility;
import com.sharedledger.domain.transaction.repository.TransactionRepository;
import com.sharedledger.domain.transaction.repository.TransactionSpecs;
import com.sharedledger.domain.transaction.service.ShareCalculator.ShareInput;
import com.sharedledger.domain.transaction.service.ShareCalculator.ShareResult;
import com.sharedledger.domain.user.entity.User;
import com.sharedledger.global.error.BusinessException;
import com.sharedledger.global.error.ErrorCode;
import com.sharedledger.global.response.PageResponse;
import com.sharedledger.global.util.AppTime;
import com.sharedledger.global.util.MoneyUtils;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import lombok.RequiredArgsConstructor;

/**
 * 수입·지출 관리 (F03, F04).
 * <ul>
 *   <li>가시성: 모든 조회는 (BOOK 거래 OR 내가 쓴 거래). 남의 PRIVATE 거래는 404 (원본 6-5)</li>
 *   <li>개인 가계부·PRIVATE 거래: 결제자·부담자 = 작성자로 강제 (D-02, D-03)</li>
 *   <li>수정·삭제: 작성자, 또는 BOOK 거래에 한해 ADMIN (D-08). 정산 잠금 거래는 불가 (D-05)</li>
 *   <li>수정은 version 으로 동시 수정을 감지하고, 부담 내역만 바뀌어도 version 을 올린다</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
public class TransactionService {

    private static final int MAX_PAGE_SIZE = 100;
    private static final long MAX_RANGE_DAYS = 366;

    private final TransactionRepository transactionRepository;
    private final BookAccessService bookAccessService;
    private final BookMemberRepository bookMemberRepository;
    private final CategoryService categoryService;
    private final PaymentMethodService paymentMethodService;
    private final AuditLogService auditLogService;
    private final StatisticsRepository statisticsRepository;
    private final EntityManager entityManager;
    private final Clock clock;

    /** 검증을 마친 거래 입력값 */
    private record Draft(Visibility visibility, BigDecimal amount, User payer, Category category,
                         PaymentMethod paymentMethod, ShareType shareType, List<ResolvedShare> shares) {
    }

    private record ResolvedShare(User user, BigDecimal ratio, BigDecimal amount) {
    }

    // ------------------------------------------------------------------ 등록·조회·수정·삭제

    @Transactional
    public TransactionResponse create(Long bookId, Long userId, SaveRequest request) {
        BookMember me = bookAccessService.requireMember(bookId, userId);
        Draft draft = resolve(me.getBook(), me.getUser(), request, null);

        Transaction tx = Transaction.create(me.getBook(), request.type(), draft.visibility(), request.title().trim(),
                draft.amount(), request.transactionDate(), draft.category(), draft.paymentMethod(), draft.payer(),
                me.getUser(), draft.shareType(), trimToNull(request.memo()));
        draft.shares().forEach(s -> tx.addShare(s.user(), s.ratio(), s.amount()));
        transactionRepository.save(tx);

        audit(userId, bookId, "TRANSACTION_CREATED", tx);
        return TransactionResponse.of(tx, canEdit(tx, me));
    }

    @Transactional(readOnly = true)
    public TransactionResponse get(Long bookId, Long transactionId, Long userId) {
        BookMember me = bookAccessService.requireMember(bookId, userId);
        Transaction tx = findVisible(bookId, transactionId, userId);
        return TransactionResponse.of(tx, canEdit(tx, me));
    }

    @Transactional
    public TransactionResponse update(Long bookId, Long transactionId, Long userId, SaveRequest request) {
        BookMember me = bookAccessService.requireMember(bookId, userId);
        Transaction tx = findVisible(bookId, transactionId, userId);
        requireEditable(tx, me);
        if (request.version() == null || !Objects.equals(request.version(), tx.getVersion())) {
            throw new BusinessException(ErrorCode.CONCURRENT_MODIFICATION);
        }
        boolean isAuthor = tx.getAuthor().getId().equals(userId);
        if (!isAuthor && request.visibility() != null && request.visibility() != tx.getVisibility()) {
            // 공개 범위는 작성자만 바꿀 수 있다 (관리자가 남의 거래를 비공개로 돌리는 것 방지)
            throw new BusinessException(ErrorCode.FORBIDDEN, "공개 범위는 작성자만 바꿀 수 있습니다.");
        }
        // 행을 잠그고 version 을 즉시 올린다: 동시 수정은 둘 중 하나가 409, 부담 내역만 바뀌어도 version 증가
        entityManager.lock(tx, LockModeType.PESSIMISTIC_FORCE_INCREMENT);

        Draft draft = resolve(me.getBook(), tx.getAuthor(), withDefaultVisibility(request, tx.getVisibility()), tx.getVisibility());
        tx.update(request.type(), draft.visibility(), request.title().trim(), draft.amount(), request.transactionDate(),
                draft.category(), draft.paymentMethod(), draft.payer(), draft.shareType(), trimToNull(request.memo()));
        tx.clearShares();
        transactionRepository.flush(); // 같은 부담자를 다시 넣기 전에 DELETE 를 먼저 반영 (uk_tx_shares_tx_user)
        draft.shares().forEach(s -> tx.addShare(s.user(), s.ratio(), s.amount()));
        transactionRepository.flush();

        audit(userId, bookId, "TRANSACTION_UPDATED", tx);
        return TransactionResponse.of(tx, canEdit(tx, me));
    }

    @Transactional
    public void delete(Long bookId, Long transactionId, Long userId) {
        BookMember me = bookAccessService.requireMember(bookId, userId);
        Transaction tx = findVisible(bookId, transactionId, userId);
        requireEditable(tx, me);
        tx.markDeleted(clock.instant());
        audit(userId, bookId, "TRANSACTION_DELETED", tx);
    }

    // ------------------------------------------------------------------ 나만 보기 → 개인 가계부 (D-34)

    /** 이 공유 가계부에 남아 있는 내 나만 보기 거래 건수 */
    @Transactional(readOnly = true)
    public PrivateSummary privateSummary(Long bookId, Long userId) {
        bookAccessService.requireMember(bookId, userId);
        return new PrivateSummary(transactionRepository.countMyPrivate(bookId, userId));
    }

    /**
     * 공유 가계부의 내 나만 보기 거래 한 건을 개인 가계부로 옮긴다.
     * 남의 거래(보이지 않음)는 404, 공개 거래는 옮길 수 없다(공유 기록이 사라지므로).
     */
    @Transactional
    public TransactionResponse moveToPersonal(Long bookId, Long transactionId, Long userId) {
        BookMember me = bookAccessService.requireMember(bookId, userId);
        BookAccessService.requireShared(me.getBook());
        List<Transaction> found = transactionRepository.findMyPrivateForUpdate(bookId, userId, transactionId);
        if (found.isEmpty()) {
            throw new BusinessException(transactionRepository.findVisible(bookId, transactionId, userId).isPresent()
                    ? ErrorCode.NOT_MOVABLE_TRANSACTION : ErrorCode.TRANSACTION_NOT_FOUND);
        }
        BookMember personal = personalBookOf(userId);
        Transaction moved = moveOne(found.getFirst(), personal, userId);
        return TransactionResponse.of(moved, canEdit(moved, personal));
    }

    /** 공유 가계부의 내 나만 보기 거래를 모두 개인 가계부로 옮긴다 (하나의 트랜잭션) */
    @Transactional
    public MoveResult moveAllToPersonal(Long bookId, Long userId) {
        BookMember me = bookAccessService.requireMember(bookId, userId);
        BookAccessService.requireShared(me.getBook());
        BookMember personal = personalBookOf(userId);
        int uncategorized = 0;
        List<Transaction> targets = transactionRepository.findMyPrivateForUpdate(bookId, userId, null);
        for (Transaction tx : targets) {
            Transaction moved = moveOne(tx, personal, userId);
            if (tx.getCategory() != null && moved.getCategory() == null) uncategorized++;
        }
        return new MoveResult(personal.getBook().getId(), targets.size(), uncategorized);
    }

    private BookMember personalBookOf(Long userId) {
        return bookMemberRepository.findActiveWithBookByUserId(userId).stream()
                .filter(m -> m.getBook().isPersonal())
                .findFirst()
                .orElseThrow(() -> new BusinessException(ErrorCode.BOOK_NOT_FOUND));
    }

    /**
     * 개인 가계부에 같은 내용의 거래를 새로 만들고 원래 거래는 소프트 삭제한다 (이력 보존).
     * 카테고리·결제 수단은 개인 가계부에 같은 이름이 있으면 연결, 없으면 비워 둔다(미분류).
     */
    private Transaction moveOne(Transaction tx, BookMember personal, Long userId) {
        if (tx.isLocked()) {
            throw new BusinessException(ErrorCode.TRANSACTION_LOCKED_BY_SETTLEMENT);
        }
        Book target = personal.getBook();
        Long categoryId = categoryService.matchInBook(target.getId(), tx.getCategory()).map(Category::getId).orElse(null);
        Long paymentMethodId = paymentMethodService.matchInBook(target.getId(), tx.getPaymentMethod())
                .map(PaymentMethod::getId).orElse(null);
        SaveRequest request = new SaveRequest(tx.getType(), Visibility.PRIVATE, tx.getTitle(), tx.getAmount(),
                tx.getTransactionDate(), categoryId, paymentMethodId, null, null, null, tx.getMemo(), null);
        Draft draft = resolve(target, personal.getUser(), request, null);

        Transaction moved = Transaction.create(target, tx.getType(), draft.visibility(), tx.getTitle(), draft.amount(),
                tx.getTransactionDate(), draft.category(), draft.paymentMethod(), draft.payer(), personal.getUser(),
                draft.shareType(), tx.getMemo());
        draft.shares().forEach(s -> moved.addShare(s.user(), s.ratio(), s.amount()));
        transactionRepository.save(moved);
        tx.markDeleted(clock.instant());

        audit(userId, tx.getBook().getId(), "TRANSACTION_MOVED_TO_PERSONAL", tx);
        audit(userId, target.getId(), "TRANSACTION_MOVED_IN", moved);
        return moved;
    }

    // ------------------------------------------------------------------ 목록·달력·합계

    @Transactional(readOnly = true)
    public PageResponse<TransactionListItem> list(Long bookId, Long userId, SearchCondition condition, int page, int size) {
        bookAccessService.requireMember(bookId, userId);
        YearMonth thisMonth = AppTime.thisMonth(clock);
        LocalDate from = condition.from() == null ? thisMonth.atDay(1) : condition.from();
        LocalDate to = condition.to() == null ? thisMonth.atEndOfMonth() : condition.to();
        validateRange(from, to);

        // 값이 없는 조건(null)은 제외하고 AND 로 묶는다. visibleIn 은 항상 포함 (PRIVATE 비노출)
        Specification<Transaction> spec = Specification.allOf(Stream.of(
                        TransactionSpecs.visibleIn(bookId, userId),
                        TransactionSpecs.dateBetween(from, to),
                        TransactionSpecs.type(condition.type()),
                        TransactionSpecs.visibility(condition.visibility()),
                        TransactionSpecs.categoryIn(condition.categoryIds()),
                        TransactionSpecs.payer(condition.memberId()),
                        TransactionSpecs.keyword(condition.keyword()))
                .filter(Objects::nonNull)
                .toList());
        PageRequest pageable = PageRequest.of(Math.max(page, 0), Math.clamp(size, 1, MAX_PAGE_SIZE),
                Sort.by(Sort.Order.desc("transactionDate"), Sort.Order.desc("id")));

        return PageResponse.from(transactionRepository.findAll(spec, pageable), t -> TransactionListItem.of(t, userId));
    }

    @Transactional(readOnly = true)
    public CalendarResponse calendar(Long bookId, Long userId, YearMonth month) {
        Book book = bookAccessService.requireMember(bookId, userId).getBook();
        YearMonth target = month == null ? AppTime.thisMonth(clock) : month;
        LocalDate from = target.atDay(1);
        LocalDate to = target.atEndOfMonth();
        List<DailySum> days = dailySums(bookId, userId, from, to);
        BigDecimal income = days.stream().map(DailySum::income).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal expense = days.stream().map(DailySum::expense).reduce(BigDecimal.ZERO, BigDecimal::add);
        // 공유 가계부: 위 합계에 들어간 내 PRIVATE 거래 금액 (통계·대시보드에는 빠진다는 안내용, D-28). 개인 가계부는 0
        List<BookTypeSum> mine = book.isShared()
                ? statisticsRepository.myPrivateByBookAndType(List.of(bookId), userId, from, to)
                : List.of();
        return new CalendarResponse(target, days, income, expense, income.subtract(expense),
                sumOf(mine, TransactionType.INCOME), sumOf(mine, TransactionType.EXPENSE));
    }

    @Transactional(readOnly = true)
    public SummaryResponse summary(Long bookId, Long userId, LocalDate from, LocalDate to) {
        bookAccessService.requireMember(bookId, userId);
        validateRange(from, to);
        List<DailySum> days = dailySums(bookId, userId, from, to);
        BigDecimal income = days.stream().map(DailySum::income).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal expense = days.stream().map(DailySum::expense).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new SummaryResponse(from, to, income, expense, income.subtract(expense));
    }

    // ------------------------------------------------------------------ internals

    /**
     * 요청을 정책에 맞게 해석·검증한다.
     * 공개 범위가 BOOK 이면 결제자·부담자는 활성 구성원이어야 하고, PRIVATE 이면 작성자 본인으로 고정한다.
     * 공유 가계부에는 PRIVATE 를 새로 만들 수 없다 (D-34) — 이미 PRIVATE 인 거래(current)를 그대로 고치는 것만 허용.
     */
    private Draft resolve(Book book, User author, SaveRequest request, Visibility current) {
        BigDecimal amount = MoneyUtils.requireWon(request.amount());
        Visibility visibility = book.isPersonal() ? Visibility.PRIVATE
                : (request.visibility() == null ? Visibility.BOOK : request.visibility());
        if (book.isShared() && visibility == Visibility.PRIVATE && current != Visibility.PRIVATE) {
            throw new BusinessException(ErrorCode.PRIVATE_NOT_ALLOWED_IN_SHARED_BOOK);
        }

        Map<Long, User> participants = visibility == Visibility.BOOK
                ? bookMemberRepository.findActiveWithUserByBookId(book.getId()).stream()
                        .map(BookMember::getUser)
                        .collect(Collectors.toMap(User::getId, Function.identity(), (a, b) -> a, LinkedHashMap::new))
                : Map.of(author.getId(), author);

        User payer = visibility == Visibility.PRIVATE || request.payerId() == null
                ? author : participant(participants, request.payerId());
        if (!participants.containsKey(payer.getId())) {
            // 작성자가 결제자인데 구성원이 아닌 경우 (수정 시 작성자가 이미 나간 거래)
            throw new BusinessException(ErrorCode.INVALID_PARTICIPANT);
        }

        Category category = request.categoryId() == null ? null
                : categoryService.requireUsable(book.getId(), request.categoryId(), request.type());
        PaymentMethod paymentMethod = request.paymentMethodId() == null ? null
                : paymentMethodService.requireUsable(book.getId(), request.paymentMethodId());

        if (request.type() == TransactionType.INCOME) {
            return new Draft(visibility, amount, payer, category, paymentMethod, null, List.of());
        }

        ShareType shareType;
        List<ShareInput> inputs;
        if (visibility == Visibility.PRIVATE) {
            shareType = ShareType.EQUAL;
            inputs = List.of(ShareInput.of(author.getId()));
        } else {
            shareType = request.shareType() == null ? ShareType.EQUAL : request.shareType();
            if (request.shares() == null || request.shares().isEmpty()) {
                if (shareType != ShareType.EQUAL) {
                    throw new BusinessException(ErrorCode.INVALID_SHARES, "부담자별 비율 또는 금액을 입력해 주세요.");
                }
                inputs = participants.keySet().stream().map(ShareInput::of).toList();   // 기본: 구성원 전원 1/N
            } else {
                inputs = request.shares().stream()
                        .map(s -> new ShareInput(participant(participants, s.userId()).getId(), s.ratio(), s.amount()))
                        .toList();
            }
        }

        List<ShareResult> results = ShareCalculator.calculate(amount, shareType, payer.getId(), inputs);
        List<ResolvedShare> shares = results.stream()
                .map(r -> new ResolvedShare(participants.get(r.userId()), r.ratio(), r.amount()))
                .toList();
        return new Draft(visibility, amount, payer, category, paymentMethod, shareType, shares);
    }

    private static User participant(Map<Long, User> participants, Long userId) {
        User user = participants.get(userId);
        if (user == null) {
            throw new BusinessException(ErrorCode.INVALID_PARTICIPANT);
        }
        return user;
    }

    private Transaction findVisible(Long bookId, Long transactionId, Long userId) {
        return transactionRepository.findVisible(bookId, transactionId, userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.TRANSACTION_NOT_FOUND));
    }

    private static boolean hasEditRight(Transaction tx, BookMember me) {
        boolean isAuthor = tx.getAuthor().getId().equals(me.getUser().getId());
        return isAuthor || (me.isAdmin() && tx.getVisibility() == Visibility.BOOK);
    }

    private static boolean canEdit(Transaction tx, BookMember me) {
        return !tx.isLocked() && hasEditRight(tx, me);
    }

    private static void requireEditable(Transaction tx, BookMember me) {
        if (!hasEditRight(tx, me)) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "작성자 또는 관리자만 수정·삭제할 수 있습니다.");
        }
        if (tx.isLocked()) {
            throw new BusinessException(ErrorCode.TRANSACTION_LOCKED_BY_SETTLEMENT);
        }
    }

    private static SaveRequest withDefaultVisibility(SaveRequest r, Visibility current) {
        if (r.visibility() != null) return r;
        return new SaveRequest(r.type(), current, r.title(), r.amount(), r.transactionDate(), r.categoryId(),
                r.paymentMethodId(), r.payerId(), r.shareType(), r.shares(), r.memo(), r.version());
    }

    private static BigDecimal sumOf(List<BookTypeSum> sums, TransactionType type) {
        return sums.stream().filter(x -> x.type() == type).map(BookTypeSum::total).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private List<DailySum> dailySums(Long bookId, Long userId, LocalDate from, LocalDate to) {
        return transactionRepository.dailySums(bookId, userId, from, to).stream()
                .map(r -> new DailySum(r.getDate(), MoneyUtils.nullToZero(r.getIncome()), MoneyUtils.nullToZero(r.getExpense())))
                .toList();
    }

    private static void validateRange(LocalDate from, LocalDate to) {
        if (from == null || to == null || from.isAfter(to) || ChronoUnit.DAYS.between(from, to) > MAX_RANGE_DAYS) {
            throw new BusinessException(ErrorCode.INVALID_DATE_RANGE);
        }
    }

    private void audit(Long userId, Long bookId, String action, Transaction tx) {
        auditLogService.record(userId, bookId, action, "TRANSACTION", tx.getId(),
                Map.of("type", tx.getType().name(), "visibility", tx.getVisibility().name(),
                        "amount", tx.getAmount().toPlainString()));
    }

    private static String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
