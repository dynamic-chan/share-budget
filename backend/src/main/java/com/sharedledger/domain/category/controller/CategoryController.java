package com.sharedledger.domain.category.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.sharedledger.domain.category.dto.CategoryDtos.CategoryResponse;
import com.sharedledger.domain.category.dto.CategoryDtos.CreateRequest;
import com.sharedledger.domain.category.dto.CategoryDtos.HideRequest;
import com.sharedledger.domain.category.dto.CategoryDtos.UpdateRequest;
import com.sharedledger.domain.category.dto.CategoryDtos.UsageResponse;
import com.sharedledger.domain.category.service.CategoryService;
import com.sharedledger.domain.transaction.entity.TransactionType;
import com.sharedledger.global.response.ApiResponse;
import com.sharedledger.global.security.AuthUser;
import com.sharedledger.global.security.CurrentUser;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@Tag(name = "Categories", description = "카테고리 (시스템 공통 + 가계부별)")
@RestController
@RequestMapping("/api/v1/books/{bookId}/categories")
@RequiredArgsConstructor
public class CategoryController {

    private final CategoryService categoryService;

    @Operation(summary = "사용 가능한 카테고리 (세부 항목·숨긴 기본 카테고리 포함, hidden 표시)")
    @GetMapping
    public ApiResponse<List<CategoryResponse>> list(@CurrentUser AuthUser me, @PathVariable Long bookId,
                                                    @RequestParam(required = false) TransactionType type) {
        return ApiResponse.ok(categoryService.list(bookId, me.id(), type));
    }

    @Operation(summary = "카테고리별 거래 수 (내가 볼 수 있는 거래 기준)")
    @GetMapping("/usage")
    public ApiResponse<List<UsageResponse>> usage(@CurrentUser AuthUser me, @PathVariable Long bookId) {
        return ApiResponse.ok(categoryService.usage(bookId, me.id()));
    }

    @Operation(summary = "기본 카테고리 숨기기 (ADMIN, 여러 개)")
    @PostMapping("/hidden")
    public ApiResponse<Void> hide(@CurrentUser AuthUser me, @PathVariable Long bookId,
                                  @Valid @RequestBody HideRequest request) {
        categoryService.hide(bookId, me.id(), request);
        return ApiResponse.ok();
    }

    @Operation(summary = "숨긴 기본 카테고리 다시 보이기 (ADMIN)")
    @DeleteMapping("/hidden/{categoryId}")
    public ApiResponse<Void> show(@CurrentUser AuthUser me, @PathVariable Long bookId, @PathVariable Long categoryId) {
        categoryService.show(bookId, categoryId, me.id());
        return ApiResponse.ok();
    }

    @Operation(summary = "카테고리·세부 항목 추가 (ADMIN)")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<CategoryResponse> create(@CurrentUser AuthUser me, @PathVariable Long bookId,
                                                @Valid @RequestBody CreateRequest request) {
        return ApiResponse.ok(categoryService.create(bookId, me.id(), request));
    }

    @Operation(summary = "카테고리 수정 (ADMIN, 사용자 정의만)")
    @PatchMapping("/{categoryId}")
    public ApiResponse<CategoryResponse> update(@CurrentUser AuthUser me, @PathVariable Long bookId,
                                                @PathVariable Long categoryId, @Valid @RequestBody UpdateRequest request) {
        return ApiResponse.ok(categoryService.update(bookId, categoryId, me.id(), request));
    }

    @Operation(summary = "카테고리 삭제 (ADMIN, 사용자 정의만, 소프트 — 세부 항목도 함께)")
    @DeleteMapping("/{categoryId}")
    public ApiResponse<Void> delete(@CurrentUser AuthUser me, @PathVariable Long bookId, @PathVariable Long categoryId) {
        categoryService.delete(bookId, categoryId, me.id());
        return ApiResponse.ok();
    }
}
