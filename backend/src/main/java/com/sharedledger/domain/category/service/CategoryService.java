package com.sharedledger.domain.category.service;

import java.time.Clock;
import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.sharedledger.domain.book.entity.BookMember;
import com.sharedledger.domain.book.service.BookAccessService;
import com.sharedledger.domain.category.dto.CategoryDtos.CategoryResponse;
import com.sharedledger.domain.category.dto.CategoryDtos.CreateRequest;
import com.sharedledger.domain.category.dto.CategoryDtos.UpdateRequest;
import com.sharedledger.domain.category.entity.Category;
import com.sharedledger.domain.category.repository.CategoryRepository;
import com.sharedledger.domain.transaction.entity.TransactionType;
import com.sharedledger.global.error.BusinessException;
import com.sharedledger.global.error.ErrorCode;

import lombok.RequiredArgsConstructor;

/**
 * 카테고리 (D-17): 시스템 공통(수정 불가) + 가계부별 사용자 정의(ADMIN 관리, 개인 가계부는 본인).
 * 삭제는 소프트 삭제라 과거 거래의 카테고리 표시는 유지된다.
 */
@Service
@RequiredArgsConstructor
public class CategoryService {

    private final CategoryRepository categoryRepository;
    private final BookAccessService bookAccessService;
    private final Clock clock;

    @Transactional(readOnly = true)
    public List<CategoryResponse> list(Long bookId, Long userId, TransactionType type) {
        bookAccessService.requireMember(bookId, userId);
        return categoryRepository.findAvailableForBook(bookId).stream()
                .filter(c -> type == null || c.getType() == type)
                .map(CategoryResponse::from)
                .toList();
    }

    @Transactional
    public CategoryResponse create(Long bookId, Long userId, CreateRequest request) {
        BookMember admin = bookAccessService.requireAdmin(bookId, userId);
        String name = request.name().trim();
        requireUniqueName(bookId, request.type(), name, null);
        Category category = categoryRepository.save(Category.custom(admin.getBook(), request.type(), name,
                request.icon(), upper(request.color()), request.sortOrder() == null ? 500 : request.sortOrder()));
        return CategoryResponse.from(category);
    }

    @Transactional
    public CategoryResponse update(Long bookId, Long categoryId, Long userId, UpdateRequest request) {
        bookAccessService.requireAdmin(bookId, userId);
        Category category = customOf(bookId, categoryId);
        String name = request.name().trim();
        requireUniqueName(bookId, category.getType(), name, categoryId);
        category.update(name, request.icon(), upper(request.color()),
                request.sortOrder() == null ? category.getSortOrder() : request.sortOrder());
        return CategoryResponse.from(category);
    }

    @Transactional
    public void delete(Long bookId, Long categoryId, Long userId) {
        bookAccessService.requireAdmin(bookId, userId);
        customOf(bookId, categoryId).markDeleted(clock.instant());
    }

    /** 거래에 지정할 카테고리 검증: 이 가계부에서 사용 가능 + 유형 일치 */
    @Transactional(readOnly = true)
    public Category requireUsable(Long bookId, Long categoryId, TransactionType type) {
        return categoryRepository.findById(categoryId)
                .filter(c -> !c.isDeleted() && c.getType() == type)
                .filter(c -> c.isSystem() || c.getBook().getId().equals(bookId))
                .orElseThrow(() -> new BusinessException(ErrorCode.INVALID_CATEGORY));
    }

    /**
     * 다른 가계부의 카테고리에 해당하는 이 가계부의 카테고리 (거래 옮기기, D-34).
     * 시스템 카테고리는 그대로, 사용자 정의는 같은 유형·같은 이름(대소문자 무시)이 있을 때만. 없으면 빈 값(미분류)
     */
    @Transactional(readOnly = true)
    public Optional<Category> matchInBook(Long bookId, Category source) {
        if (source == null) return Optional.empty();
        if (source.isSystem()) return source.isDeleted() ? Optional.empty() : Optional.of(source);
        return categoryRepository.findAvailableForBook(bookId).stream()
                .filter(c -> c.getType() == source.getType() && c.getName().equalsIgnoreCase(source.getName()))
                .findFirst();
    }

    /** 시스템 카테고리·다른 가계부 카테고리는 404 로 숨긴다 */
    private Category customOf(Long bookId, Long categoryId) {
        return categoryRepository.findById(categoryId)
                .filter(c -> !c.isDeleted() && !c.isSystem() && c.getBook().getId().equals(bookId))
                .orElseThrow(() -> new BusinessException(ErrorCode.CATEGORY_NOT_FOUND));
    }

    private void requireUniqueName(Long bookId, TransactionType type, String name, Long excludeId) {
        Optional<Category> clash = categoryRepository.findAvailableForBook(bookId).stream()
                .filter(c -> c.getType() == type && c.getName().equalsIgnoreCase(name) && !c.getId().equals(excludeId))
                .findFirst();
        if (clash.isPresent()) {
            throw new BusinessException(ErrorCode.DUPLICATE_NAME, "같은 이름의 카테고리가 이미 있습니다.");
        }
    }

    private static String upper(String color) {
        return color == null || color.isBlank() ? null : color.toUpperCase();
    }
}
