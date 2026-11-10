package com.sharedledger.domain.book.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.sharedledger.domain.book.dto.BookRequests;
import com.sharedledger.domain.book.dto.BookResponse;
import com.sharedledger.domain.book.service.BookService;
import com.sharedledger.global.response.ApiResponse;
import com.sharedledger.global.security.AuthUser;
import com.sharedledger.global.security.CurrentUser;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@Tag(name = "Books", description = "가계부")
@RestController
@RequestMapping("/api/v1/books")
@RequiredArgsConstructor
public class BookController {

    private final BookService bookService;

    @Operation(summary = "내 가계부 목록", description = "개인 가계부가 먼저, 이어서 참여 중인 공유 가계부")
    @GetMapping
    public ApiResponse<List<BookResponse>> list(@CurrentUser AuthUser me) {
        return ApiResponse.ok(bookService.list(me.id()));
    }

    @Operation(summary = "공유 가계부 생성", description = "생성자가 최초 관리자(ADMIN)가 된다.")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<BookResponse> create(@CurrentUser AuthUser me, @Valid @RequestBody BookRequests.Create request) {
        return ApiResponse.ok(bookService.create(me.id(), request));
    }

    @Operation(summary = "가계부 상세", description = "구성원이 아니면 404")
    @GetMapping("/{bookId}")
    public ApiResponse<BookResponse> get(@CurrentUser AuthUser me, @PathVariable Long bookId) {
        return ApiResponse.ok(bookService.get(bookId, me.id()));
    }

    @Operation(summary = "가계부 수정 (ADMIN)")
    @PatchMapping("/{bookId}")
    public ApiResponse<BookResponse> update(@CurrentUser AuthUser me, @PathVariable Long bookId,
                                           @Valid @RequestBody BookRequests.Update request) {
        return ApiResponse.ok(bookService.update(bookId, me.id(), request));
    }

    @Operation(summary = "공유 가계부 삭제 (ADMIN)", description = "소프트 삭제. 개인 가계부는 삭제할 수 없다.")
    @DeleteMapping("/{bookId}")
    public ApiResponse<Void> delete(@CurrentUser AuthUser me, @PathVariable Long bookId) {
        bookService.delete(bookId, me.id());
        return ApiResponse.ok();
    }
}
