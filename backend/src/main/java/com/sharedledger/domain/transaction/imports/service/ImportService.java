package com.sharedledger.domain.transaction.imports.service;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import com.sharedledger.domain.audit.service.AuditLogService;
import com.sharedledger.domain.book.entity.BookMember;
import com.sharedledger.domain.book.service.BookAccessService;
import com.sharedledger.domain.category.entity.Category;
import com.sharedledger.domain.category.repository.CategoryRepository;
import com.sharedledger.domain.transaction.dto.TransactionDtos.SaveRequest;
import com.sharedledger.domain.transaction.entity.Transaction;
import com.sharedledger.domain.transaction.entity.TransactionType;
import com.sharedledger.domain.transaction.imports.dto.ImportDtos.BatchResponse;
import com.sharedledger.domain.transaction.imports.dto.ImportDtos.ColumnRef;
import com.sharedledger.domain.transaction.imports.dto.ImportDtos.CommitRequest;
import com.sharedledger.domain.transaction.imports.dto.ImportDtos.CommitResponse;
import com.sharedledger.domain.transaction.imports.dto.ImportDtos.CommitRow;
import com.sharedledger.domain.transaction.imports.dto.ImportDtos.PreviewOptions;
import com.sharedledger.domain.transaction.imports.dto.ImportDtos.PreviewResponse;
import com.sharedledger.domain.transaction.imports.dto.ImportDtos.PreviewRow;
import com.sharedledger.domain.transaction.imports.dto.ImportDtos.RevertResponse;
import com.sharedledger.domain.transaction.imports.dto.ImportDtos.RowStatus;
import com.sharedledger.domain.transaction.imports.dto.ImportDtos.SheetRef;
import com.sharedledger.domain.transaction.imports.dto.ImportDtos;
import com.sharedledger.domain.transaction.imports.entity.ImportBatch;
import com.sharedledger.domain.transaction.imports.entity.ImportSource;
import com.sharedledger.domain.transaction.imports.entity.MerchantCategoryRule;
import com.sharedledger.domain.transaction.imports.parser.ColumnDetector;
import com.sharedledger.domain.transaction.imports.parser.ColumnMapping;
import com.sharedledger.domain.transaction.imports.parser.ImportFileException;
import com.sharedledger.domain.transaction.imports.parser.ImportFingerprint;
import com.sharedledger.domain.transaction.imports.parser.PaymentTextParser;
import com.sharedledger.domain.transaction.imports.parser.SpreadsheetReader;
import com.sharedledger.domain.transaction.imports.parser.SpreadsheetReader.RawSheet;
import com.sharedledger.domain.transaction.imports.parser.StatementParser;
import com.sharedledger.domain.transaction.imports.parser.StatementParser.ParsedRow;
import com.sharedledger.domain.transaction.imports.parser.ValueParsers;
import com.sharedledger.domain.transaction.imports.repository.ImportBatchRepository;
import com.sharedledger.domain.transaction.imports.repository.MerchantCategoryRuleRepository;
import com.sharedledger.domain.transaction.repository.TransactionRepository;
import com.sharedledger.domain.transaction.repository.TransactionRepository.BatchCountRow;
import com.sharedledger.domain.transaction.repository.TransactionRepository.ImportCompareRow;
import com.sharedledger.domain.transaction.service.TransactionService;
import com.sharedledger.domain.transaction.service.TransactionService.BulkCreator;
import com.sharedledger.global.error.BusinessException;
import com.sharedledger.global.error.ErrorCode;
import com.sharedledger.global.error.TooManyRequestsException;
import com.sharedledger.global.security.ratelimit.FixedWindowCounter;
import com.sharedledger.global.util.AppTime;

/**
 * 카드·은행 명세서 가져오기 (V2.0 2단계, D-35·D-36).
 * <ol>
 *   <li>미리보기: 파일을 메모리에서 읽어 거래 후보를 돌려준다. 아무것도 저장하지 않는다</li>
 *   <li>등록: 사용자가 고른 행을 일반 거래와 같은 규칙(가시성·부담·카테고리 검증)으로 한 트랜잭션에 등록한다</li>
 *   <li>되돌리기: 묶음 단위로 지운다. 정산에 포함된 거래는 남긴다</li>
 * </ol>
 * 중복 판단은 요청자가 볼 수 있는 거래(공유 + 내 나만 보기)만 비교하고, 행 지문은 작성자별로 유일하다 —
 * 다른 구성원의 나만 보기 거래가 있다는 사실이 드러나지 않는다 (핵심 정책 4).
 * 파일 내용·행 내용은 로그에 남기지 않는다.
 */
@Service
public class ImportService {

    static final long MAX_FILE_BYTES = 5L * 1024 * 1024;
    private static final int SAMPLE_ROWS = 5;
    private static final int COLUMN_SCAN_ROWS = 100;
    private static final int HISTORY_SIZE = 20;
    private static final int PREVIEW_PER_WINDOW = 30;
    private static final int COMMIT_PER_WINDOW = 20;
    private static final Duration WINDOW = Duration.ofMinutes(10);
    private static final int READ_SLOTS = 2;
    private static final long READ_WAIT_SECONDS = 10;

    private final BookAccessService bookAccessService;
    private final TransactionService transactionService;
    private final TransactionRepository transactionRepository;
    private final ImportBatchRepository importBatchRepository;
    private final MerchantCategoryRuleRepository ruleRepository;
    private final CategoryRepository categoryRepository;
    private final AuditLogService auditLogService;
    private final Clock clock;
    private final FixedWindowCounter limiter;
    /** 파일 읽기는 메모리를 많이 쓰므로 서버 전체에서 동시에 몇 개만 (여러 사람이 한꺼번에 큰 파일을 올려도 서버가 멈추지 않게) */
    private final Semaphore readSlots = new Semaphore(READ_SLOTS);

    @SuppressWarnings("java:S107")
    public ImportService(BookAccessService bookAccessService, TransactionService transactionService,
                         TransactionRepository transactionRepository, ImportBatchRepository importBatchRepository,
                         MerchantCategoryRuleRepository ruleRepository, CategoryRepository categoryRepository,
                         AuditLogService auditLogService, Clock clock) {
        this.bookAccessService = bookAccessService;
        this.transactionService = transactionService;
        this.transactionRepository = transactionRepository;
        this.importBatchRepository = importBatchRepository;
        this.ruleRepository = ruleRepository;
        this.categoryRepository = categoryRepository;
        this.auditLogService = auditLogService;
        this.clock = clock;
        this.limiter = new FixedWindowCounter(clock);
    }

    // ------------------------------------------------------------------ 미리보기

    /** 파일 읽기 동안 DB 연결을 붙잡지 않도록 트랜잭션 없이 실행한다 (조회는 각각 짧은 읽기) */
    public PreviewResponse preview(Long bookId, Long userId, MultipartFile file, PreviewOptions options) {
        bookAccessService.requireMember(bookId, userId);
        limit("import:preview:" + userId, PREVIEW_PER_WINDOW);

        List<RawSheet> sheets = readLimited(bytesOf(file));
        int sheetIndex = chooseSheet(sheets, options.sheet());
        List<List<String>> rows = sheets.get(sheetIndex).rows();
        if (rows.stream().allMatch(List::isEmpty)) {
            throw new BusinessException(ErrorCode.IMPORT_NO_ROWS);
        }
        int columnCount = rows.stream().limit(COLUMN_SCAN_ROWS).mapToInt(List::size).max().orElse(0);

        ColumnMapping mapping;
        boolean autoDetected = false;
        if (options.hasManualMapping()) {
            mapping = options.toMapping();
            if (!mapping.isComplete() || !mapping.fitsWithin(columnCount, rows.size())) {
                throw new BusinessException(ErrorCode.IMPORT_INVALID_MAPPING);
            }
        } else if (options.headerRow() != null) {
            // 열을 고르기 전에 머리글 줄만 바꿔 열 이름·예시를 다시 볼 때
            if (options.headerRow() < -1 || options.headerRow() >= rows.size()) {
                throw new BusinessException(ErrorCode.IMPORT_INVALID_MAPPING);
            }
            mapping = null;
        } else {
            mapping = ColumnDetector.detect(rows).orElse(null);
            autoDetected = mapping != null;
        }
        int headerRow = mapping != null ? mapping.headerRow()
                : options.headerRow() != null ? options.headerRow() : ColumnDetector.guessHeaderRow(rows);

        List<SheetRef> sheetRefs = new ArrayList<>();
        for (int i = 0; i < sheets.size(); i++) sheetRefs.add(new SheetRef(i, sheets.get(i).name()));
        List<ColumnRef> columns = columnsOf(rows, headerRow, columnCount);
        List<List<String>> samples = rows.stream().skip(headerRow + 1L)
                .filter(r -> !r.isEmpty()).limit(SAMPLE_ROWS).toList();
        String fileName = cleanFileName(file.getOriginalFilename());

        List<PreviewRow> previewRows = mapping == null ? List.of() : classify(bookId, userId,
                StatementParser.parse(rows, mapping, AppTime.today(clock)));
        return new PreviewResponse(fileName, sheetRefs, sheetIndex, autoDetected, mapping, headerRow, columns,
                samples, previewRows);
    }

    /** 결제 문자 미리보기 (D-35 3단계). 열 고르기가 없으므로 파일용 필드는 비워 둔다 */
    public PreviewResponse previewText(Long bookId, Long userId, String text) {
        bookAccessService.requireMember(bookId, userId);
        limit("import:preview:" + userId, PREVIEW_PER_WINDOW);
        List<ParsedRow> parsed = PaymentTextParser.parse(text, AppTime.today(clock));
        if (parsed.isEmpty()) throw new BusinessException(ErrorCode.IMPORT_NO_ROWS, "결제 문자에서 금액·날짜를 찾지 못했어요.");
        return new PreviewResponse(null, List.of(), 0, true, null, -1, List.of(), List.of(), classify(bookId, userId, parsed));
    }

    private List<RawSheet> readLimited(byte[] bytes) {
        boolean acquired;
        try {
            acquired = readSlots.tryAcquire(READ_WAIT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new TooManyRequestsException(ErrorCode.TOO_MANY_REQUESTS, Duration.ofSeconds(READ_WAIT_SECONDS));
        }
        if (!acquired) throw new TooManyRequestsException(ErrorCode.TOO_MANY_REQUESTS, Duration.ofSeconds(READ_WAIT_SECONDS));
        try {
            return SpreadsheetReader.read(bytes);
        } finally {
            readSlots.release();
        }
    }

    private static byte[] bytesOf(MultipartFile file) {
        if (file == null || file.isEmpty()) throw new ImportFileException(ErrorCode.IMPORT_FILE_EMPTY);
        if (file.getSize() > MAX_FILE_BYTES) throw new ImportFileException(ErrorCode.IMPORT_FILE_TOO_LARGE);
        try {
            return file.getBytes();
        } catch (IOException e) {
            throw new ImportFileException(ErrorCode.IMPORT_FILE_UNREADABLE);
        }
    }

    /** 지정한 시트, 없으면 열을 알아본 첫 시트, 그것도 없으면 내용이 있는 첫 시트 */
    private static int chooseSheet(List<RawSheet> sheets, Integer requested) {
        if (sheets.isEmpty()) throw new BusinessException(ErrorCode.IMPORT_NO_ROWS);
        if (requested != null) {
            if (requested < 0 || requested >= sheets.size()) throw new BusinessException(ErrorCode.IMPORT_INVALID_MAPPING);
            return requested;
        }
        for (int i = 0; i < sheets.size(); i++) {
            if (ColumnDetector.detect(sheets.get(i).rows()).isPresent()) return i;
        }
        for (int i = 0; i < sheets.size(); i++) {
            if (sheets.get(i).rows().stream().anyMatch(r -> !r.isEmpty())) return i;
        }
        return 0;
    }

    private static List<ColumnRef> columnsOf(List<List<String>> rows, int headerRow, int columnCount) {
        List<String> header = headerRow >= 0 ? rows.get(headerRow) : List.of();
        List<ColumnRef> columns = new ArrayList<>();
        for (int c = 0; c < columnCount; c++) {
            String name = c < header.size() ? header.get(c) : "";
            columns.add(new ColumnRef(c, name.isBlank() ? columnLetter(c) + "열" : name));
        }
        return columns;
    }

    static String columnLetter(int index) {
        StringBuilder sb = new StringBuilder();
        for (int n = index + 1; n > 0; n = (n - 1) / 26) sb.insert(0, (char) ('A' + (n - 1) % 26));
        return sb.toString();
    }

    private record CompareKey(LocalDate date, String amount, TransactionType type, String title) {
        static CompareKey of(LocalDate date, BigDecimal amount, TransactionType type, String title) {
            return new CompareKey(date, ImportFingerprint.amountKey(amount), type, ValueParsers.merchantKey(title));
        }
    }

    /** 순번·지문을 매기고 이미 가져온 행·중복 의심 행·카테고리 추천을 붙인다 */
    private List<PreviewRow> classify(Long bookId, Long userId, List<ParsedRow> parsed) {
        if (parsed.size() > ImportDtos.MAX_ROWS) throw new BusinessException(ErrorCode.IMPORT_TOO_MANY_ROWS);

        Map<CompareKey, Integer> seen = new HashMap<>();
        int[] occurrences = new int[parsed.size()];
        String[] fingerprints = new String[parsed.size()];
        LocalDate from = null;
        LocalDate to = null;
        for (int i = 0; i < parsed.size(); i++) {
            ParsedRow row = parsed.get(i);
            if (row.status() == StatementParser.Status.INVALID) continue;
            CompareKey key = CompareKey.of(row.date(), row.amount(), row.type(), row.title());
            occurrences[i] = seen.merge(key, 1, Integer::sum) - 1;
            fingerprints[i] = ImportFingerprint.of(bookId, row.date(), row.amount(), row.type(), row.title(), occurrences[i]);
            from = from == null || row.date().isBefore(from) ? row.date() : from;
            to = to == null || row.date().isAfter(to) ? row.date() : to;
        }
        if (from == null) {
            return parsed.stream().map(r -> toPreview(r, RowStatus.INVALID, r.message(), 0, null)).toList();
        }

        Set<String> fileFingerprints = new HashSet<>();
        for (String fp : fingerprints) if (fp != null) fileFingerprints.add(fp);
        Set<String> imported = new HashSet<>(transactionRepository.findMyImportFingerprints(bookId, userId, fileFingerprints));

        // 비교 대상: 내가 볼 수 있는 거래. 이미 가져온 행에 해당하는 내 거래는 빼고 센다
        Map<CompareKey, Integer> existing = new HashMap<>();
        for (ImportCompareRow t : transactionRepository.findVisibleForImportCompare(bookId, userId, from, to)) {
            boolean alreadyImportedRow = userId.equals(t.getAuthorId()) && t.getFingerprint() != null
                    && imported.contains(t.getFingerprint());
            if (!alreadyImportedRow) existing.merge(CompareKey.of(t.getDate(), t.getAmount(), t.getType(), t.getTitle()), 1, Integer::sum);
        }

        Map<String, Category> suggestions = suggestions(bookId, userId, parsed);

        List<PreviewRow> result = new ArrayList<>(parsed.size());
        for (int i = 0; i < parsed.size(); i++) {
            ParsedRow row = parsed.get(i);
            if (row.status() == StatementParser.Status.INVALID) {
                result.add(toPreview(row, RowStatus.INVALID, row.message(), 0, null));
                continue;
            }
            Category suggested = suggestions.get(ValueParsers.merchantKey(row.title()));
            Long categoryId = suggested != null && suggested.getType() == row.type() ? suggested.getId() : null;
            if (imported.contains(fingerprints[i])) {
                result.add(toPreview(row, RowStatus.IMPORTED, "이미 가져온 내역이에요.", occurrences[i], categoryId));
                continue;
            }
            CompareKey key = CompareKey.of(row.date(), row.amount(), row.type(), row.title());
            boolean duplicate = existing.getOrDefault(key, 0) > 0;
            if (duplicate) existing.merge(key, -1, Integer::sum);
            if (row.status() == StatementParser.Status.CANCELLED) {
                result.add(toPreview(row, RowStatus.CANCELLED, row.message(), occurrences[i], categoryId));
            } else if (duplicate) {
                result.add(toPreview(row, RowStatus.DUPLICATE, "날짜·금액·내용이 같은 거래가 이미 있어요.", occurrences[i], categoryId));
            } else {
                result.add(toPreview(row, RowStatus.READY, null, occurrences[i], categoryId));
            }
        }
        return result;
    }

    private static PreviewRow toPreview(ParsedRow r, RowStatus status, String message, int occurrence, Long categoryId) {
        return new PreviewRow(r.rowNumber(), r.date(), r.title(), r.amount(), r.type(), status, message, occurrence, categoryId);
    }

    /** 가맹점별로 전에 고른 카테고리 (지금도 이 가계부에서 쓸 수 있는 것만) */
    private Map<String, Category> suggestions(Long bookId, Long userId, List<ParsedRow> parsed) {
        Set<String> keys = parsed.stream().map(r -> ValueParsers.merchantKey(r.title()))
                .filter(k -> !k.isEmpty()).collect(Collectors.toSet());
        if (keys.isEmpty()) return Map.of();
        List<MerchantCategoryRule> rules = ruleRepository.findByKeys(userId, bookId, keys);
        if (rules.isEmpty()) return Map.of();
        Map<Long, Category> usable = categoryRepository.findAvailableForBook(bookId).stream()
                .collect(Collectors.toMap(Category::getId, Function.identity()));
        Map<String, Category> result = new HashMap<>();
        for (MerchantCategoryRule rule : rules) {
            Category category = usable.get(rule.getCategory().getId());
            if (category != null) result.put(rule.getMerchantKey(), category);
        }
        return result;
    }

    // ------------------------------------------------------------------ 등록

    @Transactional
    public CommitResponse commit(Long bookId, Long userId, CommitRequest request) {
        BookMember me = bookAccessService.requireMember(bookId, userId);
        limit("import:commit:" + userId, COMMIT_PER_WINDOW);

        // 지문을 다시 계산한다 (내용은 미리보기와 같은 규칙으로 정리 — 카드·계좌 번호는 뒤 4자리만)
        Map<String, CommitRow> unique = new LinkedHashMap<>();
        Map<String, String> titles = new HashMap<>();
        int skipped = 0;
        for (CommitRow row : request.rows()) {
            String title = ValueParsers.cleanTitle(row.title());
            if (title.isEmpty()) throw new BusinessException(ErrorCode.VALIDATION_FAILED, row.rowNumber() + "번째 줄: 내용이 비어 있어요.");
            String fp = ImportFingerprint.of(bookId, row.transactionDate(), row.amount(), row.type(), title, row.occurrence());
            if (unique.putIfAbsent(fp, row) != null) {
                skipped++;
            } else {
                titles.put(fp, title);
            }
        }
        Set<String> existing = new HashSet<>(transactionRepository.findMyImportFingerprints(bookId, userId, unique.keySet()));
        skipped += existing.size();
        existing.forEach(unique::remove);
        if (unique.isEmpty()) {
            throw new BusinessException(ErrorCode.IMPORT_NO_ROWS, "이미 가져온 내역이에요.");
        }

        Instant now = clock.instant();
        ImportSource source = request.source() == null ? ImportSource.FILE : request.source();
        String fileName = source == ImportSource.FILE ? cleanFileName(request.fileName()) : null;
        ImportBatch batch = importBatchRepository.save(ImportBatch.start(me.getBook(), me.getUser(), source, fileName, now));
        BulkCreator creator = transactionService.bulkCreator(me);
        Map<String, Category> chosen = new LinkedHashMap<>();
        int created = 0;
        for (Map.Entry<String, CommitRow> entry : unique.entrySet()) {
            CommitRow row = entry.getValue();
            String title = titles.get(entry.getKey());
            SaveRequest save = new SaveRequest(row.type(), row.visibility(), title, row.amount(), row.transactionDate(),
                    row.categoryId(), request.paymentMethodId(), null, null, null, null, null);
            Transaction tx;
            try {
                tx = creator.create(save, batch.getId(), entry.getKey());
            } catch (BusinessException e) {
                throw new BusinessException(e.getErrorCode(), row.rowNumber() + "번째 줄: " + e.getMessage());
            }
            created++;
            if (tx.getCategory() != null) chosen.put(ValueParsers.merchantKey(title), tx.getCategory());
        }
        batch.complete(created);
        rememberCategories(me, chosen, now);

        auditLogService.record(userId, bookId, "IMPORT_CREATED", "IMPORT_BATCH", batch.getId(),
                Map.of("source", source.name(), "created", created, "skipped", skipped));
        return new CommitResponse(batch.getId(), created, skipped);
    }

    /** 고른 카테고리를 가맹점별로 기억한다 (다음 가져오기의 추천) */
    private void rememberCategories(BookMember me, Map<String, Category> chosen, Instant now) {
        chosen.keySet().removeIf(String::isEmpty);
        if (chosen.isEmpty()) return;
        Map<String, MerchantCategoryRule> rules = ruleRepository
                .findByKeys(me.getUser().getId(), me.getBook().getId(), chosen.keySet()).stream()
                .collect(Collectors.toMap(MerchantCategoryRule::getMerchantKey, Function.identity()));
        chosen.forEach((key, category) -> {
            MerchantCategoryRule rule = rules.get(key);
            if (rule == null) {
                ruleRepository.save(MerchantCategoryRule.of(me.getUser(), me.getBook(), key, category, now));
            } else if (!Objects.equals(rule.getCategory().getId(), category.getId())) {
                rule.changeCategory(category, now);
            }
        });
    }

    // ------------------------------------------------------------------ 기록·되돌리기

    @Transactional(readOnly = true)
    public List<BatchResponse> history(Long bookId, Long userId) {
        bookAccessService.requireMember(bookId, userId);
        List<ImportBatch> batches = importBatchRepository.findRecent(bookId, userId, PageRequest.of(0, HISTORY_SIZE));
        if (batches.isEmpty()) return List.of();
        Map<Long, BatchCountRow> counts = transactionRepository
                .countAliveByImportBatch(batches.stream().map(ImportBatch::getId).toList()).stream()
                .collect(Collectors.toMap(BatchCountRow::getBatchId, Function.identity()));
        return batches.stream()
                .map(b -> {
                    BatchCountRow c = counts.get(b.getId());
                    return BatchResponse.of(b, c == null ? 0 : c.getRemaining(), c == null ? 0 : c.getLocked());
                })
                .toList();
    }

    /** 가져온 사람만 되돌릴 수 있다. 정산에 포함된 거래는 남기고 나머지를 지운다 */
    @Transactional
    public RevertResponse revert(Long bookId, Long batchId, Long userId) {
        bookAccessService.requireMember(bookId, userId);
        ImportBatch batch = importBatchRepository.findMine(bookId, batchId, userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.IMPORT_NOT_FOUND));
        if (batch.isReverted()) throw new BusinessException(ErrorCode.IMPORT_ALREADY_REVERTED);

        Instant now = clock.instant();
        int deleted = 0;
        int kept = 0;
        for (Transaction tx : transactionRepository.findAliveByImportBatchForUpdate(batch.getId())) {
            if (tx.isLocked()) {
                kept++;
            } else {
                tx.markDeleted(now);
                deleted++;
            }
        }
        batch.revert(now);
        auditLogService.record(userId, bookId, "IMPORT_REVERTED", "IMPORT_BATCH", batch.getId(),
                Map.of("deleted", deleted, "keptLocked", kept));
        return new RevertResponse(deleted, kept);
    }

    // ------------------------------------------------------------------ internals

    private void limit(String key, int perWindow) {
        limiter.hit(key, perWindow, WINDOW, WINDOW).ifPresent(wait -> {
            throw new TooManyRequestsException(ErrorCode.TOO_MANY_REQUESTS, wait);
        });
    }

    /** 표시용 파일 이름: 경로 제거, 200자 */
    static String cleanFileName(String name) {
        if (name == null) return null;
        String base = name.replace('\\', '/');
        base = base.substring(base.lastIndexOf('/') + 1).strip();
        base = base.replaceAll("\\p{Cntrl}", "");
        if (base.isEmpty()) return null;
        return base.length() > 200 ? base.substring(0, 200) : base;
    }
}
