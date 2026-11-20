package com.sharedledger.domain.category.dto;

import java.util.List;

import com.sharedledger.domain.category.entity.Category;
import com.sharedledger.domain.transaction.entity.TransactionType;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public final class CategoryDtos {

    private CategoryDtos() {
    }

    /**
     * system=true 면 시스템 공통 카테고리 (수정·삭제 불가, 숨기기만 가능).
     * parentId 가 있으면 세부 항목이고, hidden=true 면 이 가계부에서 숨긴 기본 카테고리다 (D-40).
     * 숨긴 카테고리도 내려 준다 — 이미 그 카테고리로 기록한 거래를 표시·수정할 수 있어야 하기 때문.
     */
    public record CategoryResponse(Long id, TransactionType type, String name, String icon, String color, int sortOrder,
                                   boolean system, Long parentId, boolean hidden) {
        public static CategoryResponse from(Category c, boolean hidden) {
            return new CategoryResponse(c.getId(), c.getType(), c.getName(), c.getIcon(), c.getColor(), c.getSortOrder(),
                    c.isSystem(), c.isChild() ? c.getParent().getId() : null, hidden);
        }
    }

    /** parentId 를 주면 그 카테고리의 세부 항목으로 만든다 (유형은 상위와 같아야 한다) */
    public record CreateRequest(
            @NotNull(message = "수입/지출을 선택해 주세요.") TransactionType type,
            @NotBlank(message = "카테고리 이름을 입력해 주세요.") @Size(max = 30, message = "30자 이하로 입력해 주세요.") String name,
            @Size(max = 30) String icon,
            @Pattern(regexp = "^#[0-9A-Fa-f]{6}$", message = "색상은 #RRGGBB 형식이어야 합니다.") String color,
            @Min(0) @Max(9999) Integer sortOrder,
            Long parentId
    ) {
    }

    public record UpdateRequest(
            @NotBlank(message = "카테고리 이름을 입력해 주세요.") @Size(max = 30, message = "30자 이하로 입력해 주세요.") String name,
            @Size(max = 30) String icon,
            @Pattern(regexp = "^#[0-9A-Fa-f]{6}$", message = "색상은 #RRGGBB 형식이어야 합니다.") String color,
            @Min(0) @Max(9999) Integer sortOrder
    ) {
    }

    /** 기본 카테고리 숨기기 (여러 개 한 번에) */
    public record HideRequest(@NotEmpty(message = "숨길 카테고리를 골라 주세요.") @Size(max = 100) List<@NotNull Long> categoryIds) {
    }

    /** 카테고리별 거래 수 (요청자가 볼 수 있는 거래 기준) */
    public record UsageResponse(Long categoryId, long count) {
    }
}
