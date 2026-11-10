package com.sharedledger.domain.invitation.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.sharedledger.domain.book.dto.BookResponse;
import com.sharedledger.domain.invitation.dto.InvitationDtos.CreateRequest;
import com.sharedledger.domain.invitation.dto.InvitationDtos.InvitationResponse;
import com.sharedledger.domain.invitation.dto.InvitationDtos.PreviewResponse;
import com.sharedledger.domain.invitation.dto.InvitationDtos.ReceivedResponse;
import com.sharedledger.domain.invitation.service.InvitationService;
import com.sharedledger.global.response.ApiResponse;
import com.sharedledger.global.security.AuthUser;
import com.sharedledger.global.security.CurrentUser;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@Tag(name = "Invitations", description = "가계부 초대 (코드·링크 / 사용자 지정)")
@RestController
@RequiredArgsConstructor
public class InvitationController {

    private final InvitationService invitationService;

    // ---------------------------------------------------------------- 관리자: 가계부 초대 관리

    @Operation(summary = "초대 생성 (ADMIN)", description = "CODE: 코드·링크 / USER: 가입한 사용자 이메일로 지정. 개인 가계부는 불가.")
    @PostMapping("/api/v1/books/{bookId}/invitations")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<InvitationResponse> create(@CurrentUser AuthUser me, @PathVariable Long bookId,
                                                  @Valid @RequestBody CreateRequest request) {
        return ApiResponse.ok(invitationService.create(bookId, me.id(), request));
    }

    @Operation(summary = "사용 가능한 초대 목록 (ADMIN)")
    @GetMapping("/api/v1/books/{bookId}/invitations")
    public ApiResponse<List<InvitationResponse>> list(@CurrentUser AuthUser me, @PathVariable Long bookId) {
        return ApiResponse.ok(invitationService.listPending(bookId, me.id()));
    }

    @Operation(summary = "초대 회수 (ADMIN)")
    @DeleteMapping("/api/v1/books/{bookId}/invitations/{invitationId}")
    public ApiResponse<Void> revoke(@CurrentUser AuthUser me, @PathVariable Long bookId, @PathVariable Long invitationId) {
        invitationService.revoke(bookId, invitationId, me.id());
        return ApiResponse.ok();
    }

    // ---------------------------------------------------------------- 초대받은 사용자

    @Operation(summary = "초대 미리보기", description = "만료·소진 시 410, 볼 수 없는 초대는 404")
    @GetMapping("/api/v1/invitations/{code}")
    public ApiResponse<PreviewResponse> preview(@CurrentUser AuthUser me, @PathVariable String code) {
        return ApiResponse.ok(invitationService.preview(code, me.id()));
    }

    @Operation(summary = "초대 수락", description = "구성원(MEMBER)으로 참여하고 가계부 정보를 돌려준다.")
    @PostMapping("/api/v1/invitations/{code}/accept")
    public ApiResponse<BookResponse> accept(@CurrentUser AuthUser me, @PathVariable String code) {
        return ApiResponse.ok(invitationService.accept(code, me.id()));
    }

    @Operation(summary = "초대 거절", description = "사용자 지정 초대(USER)만 가능")
    @PostMapping("/api/v1/invitations/{code}/decline")
    public ApiResponse<Void> decline(@CurrentUser AuthUser me, @PathVariable String code) {
        invitationService.decline(code, me.id());
        return ApiResponse.ok();
    }

    @Operation(summary = "내가 받은 초대")
    @GetMapping("/api/v1/users/me/invitations")
    public ApiResponse<List<ReceivedResponse>> received(@CurrentUser AuthUser me) {
        return ApiResponse.ok(invitationService.received(me.id()));
    }
}
