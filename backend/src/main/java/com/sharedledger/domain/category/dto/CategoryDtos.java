package com.sharedledger.domain.category.dto;

import com.sharedledger.domain.category.entity.Category;
import com.sharedledger.domain.transaction.entity.TransactionType;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public final class CategoryDtos {

    private CategoryDtos() {
    }

    /** system=true 면 시스템 공통 카테고리 (수정·삭제 불가) */
    public record CategoryResponse(Long id, TransactionType type, String name, String icon, String color, int sortOrder,
                                   boolean system) {
        public static CategoryResponse from(Category c) {
            return new CategoryResponse(c.getId(), c.getType(), c.getName(), c.getIcon(), c.getColor(), c.getSortOrder(),
                    c.isSystem());
        }
    }

    public record CreateRequest(
            @NotNull(message = "수입/지출을 선택해 주세요.") TransactionType type,
            @NotBlank(message = "카테고리 이름을 입력해 주세요.") @Size(max = 30, message = "30자 이하로 입력해 주세요.") String name,
            @Size(max = 30) String icon,
            @Pattern(regexp = "^#[0-9A-Fa-f]{6}$", message = "색상은 #RRGGBB 형식이어야 합니다.") String color,
            @Min(0) @Max(9999) Integer sortOrder
    ) {
    }

    public record UpdateRequest(
            @NotBlank(message = "카테고리 이름을 입력해 주세요.") @Size(max = 30, message = "30자 이하로 입력해 주세요.") String name,
            @Size(max = 30) String icon,
            @Pattern(regexp = "^#[0-9A-Fa-f]{6}$", message = "색상은 #RRGGBB 형식이어야 합니다.") String color,
            @Min(0) @Max(9999) Integer sortOrder
    ) {
    }
}
