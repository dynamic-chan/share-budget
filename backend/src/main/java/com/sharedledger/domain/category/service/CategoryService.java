package com.sharedledger.domain.category.service;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.sharedledger.domain.book.entity.BookMember;
import com.sharedledger.domain.book.service.BookAccessService;
import com.sharedledger.domain.category.dto.CategoryDtos.CategoryResponse;
import com.sharedledger.domain.category.dto.CategoryDtos.CreateRequest;
import com.sharedledger.domain.category.dto.CategoryDtos.HideRequest;
import com.sharedledger.domain.category.dto.CategoryDtos.UpdateRequest;
import com.sharedledger.domain.category.dto.CategoryDtos.UsageResponse;
import com.sharedledger.domain.category.entity.BookHiddenCategory;
import com.sharedledger.domain.category.entity.Category;
import com.sharedledger.domain.category.repository.BookHiddenCategoryRepository;
import com.sharedledger.domain.category.repository.CategoryRepository;
import com.sharedledger.domain.transaction.entity.TransactionType;
import com.sharedledger.domain.transaction.repository.TransactionRepository;
import com.sharedledger.global.error.BusinessException;
import com.sharedledger.global.error.ErrorCode;

import lombok.RequiredArgsConstructor;

/**
 * 카테고리 (D-17, D-40): 시스템 공통(수정 불가, 가계부별 숨기기만) + 가계부별 사용자 정의(ADMIN 관리, 개인 가계부는 본인).
 * 사용자 정의 카테고리 아래 또는 시스템 카테고리 아래에 세부 항목(2단계)을 둘 수 있다.
 * 삭제는 소프트 삭제라 과거 거래의 카테고리 표시는 유지된다.
 */
@Service
@RequiredArgsConstructor
public class CategoryService {

    private final CategoryRepository categoryRepository;
    private final BookHiddenCategoryRepository hiddenRepository;
    private final TransactionRepository transactionRepository;
    private final BookAccessService bookAccessService;
    private final Clock clock;

    /** 숨긴 기본 카테고리까지 모두 (hidden 표시). 고르기 목록에서 빼는 건 화면이 한다 */
    @Transactional(readOnly = true)
    public List<CategoryResponse> list(Long bookId, Long userId, TransactionType type) {
        bookAccessService.requireMember(bookId, userId);
        Set<Long> hidden = hiddenRepository.findCategoryIds(bookId);
        return categoryRepository.findAvailableForBook(bookId).stream()
                .filter(c -> type == null || c.getType() == type)
                .map(c -> CategoryResponse.from(c, hidden.contains(c.top().getId())))
                .toList();
    }

    /** 카테고리별 거래 수 — 요청자가 볼 수 있는 거래만 센다 (남의 나만 보기 거래 비노출) */
    @Transactional(readOnly = true)
    public List<UsageResponse> usage(Long bookId, Long userId) {
        bookAccessService.requireMember(bookId, userId);
        return transactionRepository.countVisibleByCategory(bookId, userId).stream()
                .map(r -> new UsageResponse(r.getCategoryId(), r.getCount()))
                .toList();
    }

    @Transactional
    public CategoryResponse create(Long bookId, Long userId, CreateRequest request) {
        BookMember admin = bookAccessService.requireAdmin(bookId, userId);
        String name = request.name().trim();
        int sortOrder = request.sortOrder() == null ? 500 : request.sortOrder();
        Category category;
        if (request.parentId() != null) {
            Category parent = parentOf(bookId, request.parentId(), request.type());
            requireUniqueName(bookId, request.type(), parent.getId(), name, null);
            category = Category.child(admin.getBook(), parent, name, sortOrder);
        } else {
            requireUniqueName(bookId, request.type(), null, name, null);
            category = Category.custom(admin.getBook(), request.type(), name, request.icon(), upper(request.color()), sortOrder);
        }
        return CategoryResponse.from(categoryRepository.save(category), false);
    }

    @Transactional
    public CategoryResponse update(Long bookId, Long categoryId, Long userId, UpdateRequest request) {
        bookAccessService.requireAdmin(bookId, userId);
        Category category = customOf(bookId, categoryId);
        String name = request.name().trim();
        requireUniqueName(bookId, category.getType(), category.isChild() ? category.getParent().getId() : null, name, categoryId);
        // 세부 항목은 상위 색을 따르므로 색·아이콘을 따로 두지 않는다
        category.update(name, category.isChild() ? null : request.icon(), category.isChild() ? null : upper(request.color()),
                request.sortOrder() == null ? category.getSortOrder() : request.sortOrder());
        return CategoryResponse.from(category, false);
    }

    /** 사용자 정의 카테고리 삭제. 최상위면 그 세부 항목도 함께 지운다 */
    @Transactional
    public void delete(Long bookId, Long categoryId, Long userId) {
        bookAccessService.requireAdmin(bookId, userId);
        Category category = customOf(bookId, categoryId);
        Instant now = clock.instant();
        if (!category.isChild()) {
            categoryRepository.findAvailableForBook(bookId).stream()
                    .filter(c -> c.isChild() && c.getParent().getId().equals(categoryId))
                    .forEach(c -> c.markDeleted(now));
        }
        category.markDeleted(now);
    }

    /** 기본(시스템) 카테고리를 이 가계부의 고르기 목록에서 숨긴다. 이미 숨긴 건 그대로 둔다 */
    @Transactional
    public void hide(Long bookId, Long userId, HideRequest request) {
        bookAccessService.requireAdmin(bookId, userId);
        Map<Long, Category> available = categoryRepository.findAvailableForBook(bookId).stream()
                .collect(Collectors.toMap(Category::getId, Function.identity()));
        Set<Long> already = hiddenRepository.findCategoryIds(bookId);
        Instant now = clock.instant();
        for (Long id : new LinkedHashSet<>(request.categoryIds())) {
            Category category = available.get(id);
            if (category == null) throw new BusinessException(ErrorCode.CATEGORY_NOT_FOUND);
            if (!category.isSystem()) {
                throw new BusinessException(ErrorCode.INVALID_CATEGORY, "기본 카테고리만 숨길 수 있어요. 직접 만든 카테고리는 삭제해 주세요.");
            }
            if (!already.contains(id)) hiddenRepository.save(BookHiddenCategory.of(bookId, id, userId, now));
        }
    }

    /** 숨긴 기본 카테고리를 다시 보이게 한다 */
    @Transactional
    public void show(Long bookId, Long categoryId, Long userId) {
        bookAccessService.requireAdmin(bookId, userId);
        hiddenRepository.deleteById(new BookHiddenCategory.Key(bookId, categoryId));
    }

    /** 거래에 지정할 카테고리 검증: 이 가계부에서 사용 가능 + 유형 일치 (숨긴 카테고리도 허용 — 숨기기는 화면 목록 설정) */
    @Transactional(readOnly = true)
    public Category requireUsable(Long bookId, Long categoryId, TransactionType type) {
        return categoryRepository.findById(categoryId)
                .filter(c -> !c.isDeleted() && c.getType() == type)
                .filter(c -> c.isSystem() || c.getBook().getId().equals(bookId))
                .orElseThrow(() -> new BusinessException(ErrorCode.INVALID_CATEGORY));
    }

    /** 세부 항목의 상위: 이 가계부에서 쓸 수 있는 최상위 카테고리 + 유형 일치 */
    private Category parentOf(Long bookId, Long parentId, TransactionType type) {
        Category parent = categoryRepository.findById(parentId)
                .filter(c -> !c.isDeleted() && (c.isSystem() || c.getBook().getId().equals(bookId)))
                .orElseThrow(() -> new BusinessException(ErrorCode.CATEGORY_NOT_FOUND));
        if (parent.isChild()) {
            throw new BusinessException(ErrorCode.INVALID_CATEGORY, "세부 항목 아래에는 다시 세부 항목을 만들 수 없어요.");
        }
        if (parent.getType() != type) {
            throw new BusinessException(ErrorCode.INVALID_CATEGORY, "상위 카테고리와 수입/지출이 같아야 해요.");
        }
        return parent;
    }

    /** 시스템 카테고리·다른 가계부 카테고리는 404 로 숨긴다 */
    private Category customOf(Long bookId, Long categoryId) {
        return categoryRepository.findById(categoryId)
                .filter(c -> !c.isDeleted() && !c.isSystem() && c.getBook().getId().equals(bookId))
                .orElseThrow(() -> new BusinessException(ErrorCode.CATEGORY_NOT_FOUND));
    }

    /** 같은 상위 안(최상위끼리, 같은 상위의 세부 항목끼리)에서만 이름이 겹치면 안 된다 */
    private void requireUniqueName(Long bookId, TransactionType type, Long parentId, String name, Long excludeId) {
        boolean clash = categoryRepository.findAvailableForBook(bookId).stream()
                .anyMatch(c -> c.getType() == type
                        && Objects.equals(c.isChild() ? c.getParent().getId() : null, parentId)
                        && c.getName().equalsIgnoreCase(name)
                        && !c.getId().equals(excludeId));
        if (clash) {
            throw new BusinessException(ErrorCode.DUPLICATE_NAME, "같은 이름의 카테고리가 이미 있습니다.");
        }
    }

    private static String upper(String color) {
        return color == null || color.isBlank() ? null : color.toUpperCase();
    }
}
