package com.sharedledger.domain.book.controller;

import java.util.List;

import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.sharedledger.domain.book.dto.BookRequests;
import com.sharedledger.domain.book.dto.MemberResponse;
import com.sharedledger.domain.book.service.MemberService;
import com.sharedledger.global.response.ApiResponse;
import com.sharedledger.global.security.AuthUser;
import com.sharedledger.global.security.CurrentUser;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@Tag(name = "Members", description = "가계부 구성원")
@RestController
@RequestMapping("/api/v1/books/{bookId}/members")
@RequiredArgsConstructor
public class MemberController {

    private final MemberService memberService;

    @Operation(summary = "구성원 목록")
    @GetMapping
    public ApiResponse<List<MemberResponse>> list(@CurrentUser AuthUser me, @PathVariable Long bookId) {
        return ApiResponse.ok(memberService.list(bookId, me.id()));
    }

    /** "me" 경로가 {memberId} 보다 먼저 매칭되도록 리터럴 경로로 선언한다. */
    @Operation(summary = "가계부 나가기", description = "마지막 관리자는 위임 후 나갈 수 있다. 마지막 구성원이 나가면 가계부가 삭제된다.")
    @DeleteMapping("/me")
    public ApiResponse<Void> leave(@CurrentUser AuthUser me, @PathVariable Long bookId) {
        memberService.leave(bookId, me.id());
        return ApiResponse.ok();
    }

    @Operation(summary = "권한 변경 (ADMIN)")
    @PatchMapping("/{memberId}/role")
    public ApiResponse<MemberResponse> changeRole(@CurrentUser AuthUser me, @PathVariable Long bookId,
                                                  @PathVariable Long memberId,
                                                  @Valid @RequestBody BookRequests.ChangeRole request) {
        return ApiResponse.ok(memberService.changeRole(bookId, memberId, request.role(), me.id()));
    }

    @Operation(summary = "구성원 제외 (ADMIN)")
    @DeleteMapping("/{memberId}")
    public ApiResponse<Void> remove(@CurrentUser AuthUser me, @PathVariable Long bookId, @PathVariable Long memberId) {
        memberService.remove(bookId, memberId, me.id());
        return ApiResponse.ok();
    }
}
