package com.sharedledger.domain.transaction.imports.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.sharedledger.domain.transaction.imports.dto.ImportDtos.BatchResponse;
import com.sharedledger.domain.transaction.imports.dto.ImportDtos.CommitRequest;
import com.sharedledger.domain.transaction.imports.dto.ImportDtos.CommitResponse;
import com.sharedledger.domain.transaction.imports.dto.ImportDtos.PreviewOptions;
import com.sharedledger.domain.transaction.imports.dto.ImportDtos.PreviewResponse;
import com.sharedledger.domain.transaction.imports.dto.ImportDtos.RevertResponse;
import com.sharedledger.domain.transaction.imports.dto.ImportDtos.TextPreviewRequest;
import com.sharedledger.domain.transaction.imports.service.ImportService;
import com.sharedledger.global.response.ApiResponse;
import com.sharedledger.global.security.AuthUser;
import com.sharedledger.global.security.CurrentUser;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@Tag(name = "Imports", description = "카드·은행 명세서·결제 문자 가져오기")
@RestController
@RequestMapping("/api/v1/books/{bookId}/imports")
@RequiredArgsConstructor
public class ImportController {

    private final ImportService importService;

    @Operation(summary = "명세서 미리보기",
            description = "xlsx·xls·CSV(5MB). 저장하지 않고 거래 후보를 돌려준다. 열을 지정하면 자동 인식 대신 그 열을 쓴다")
    @PostMapping(value = "/preview", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<PreviewResponse> preview(@CurrentUser AuthUser me, @PathVariable Long bookId,
                                                @RequestPart("file") MultipartFile file,
                                                @RequestParam(required = false) Integer sheet,
                                                @RequestParam(required = false) Integer headerRow,
                                                @RequestParam(required = false) Integer date,
                                                @RequestParam(required = false) Integer title,
                                                @RequestParam(required = false) Integer amount,
                                                @RequestParam(required = false) Integer withdrawal,
                                                @RequestParam(required = false) Integer deposit) {
        PreviewOptions options = new PreviewOptions(sheet, headerRow, date, title, amount, withdrawal, deposit);
        return ApiResponse.ok(importService.preview(bookId, me.id(), file, options));
    }

    @Operation(summary = "결제 문자 미리보기",
            description = "카드 승인·은행 입출금 문자를 붙여넣은 글(20,000자)에서 거래 후보를 찾는다. 원문은 저장하지 않는다")
    @PostMapping("/text-preview")
    public ApiResponse<PreviewResponse> previewText(@CurrentUser AuthUser me, @PathVariable Long bookId,
                                                    @Valid @RequestBody TextPreviewRequest request) {
        return ApiResponse.ok(importService.previewText(bookId, me.id(), request.text()));
    }

    @Operation(summary = "가져오기 등록", description = "고른 행을 거래로 등록한다. 이미 가져온 행은 건너뛴다 (최대 500건)")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<CommitResponse> commit(@CurrentUser AuthUser me, @PathVariable Long bookId,
                                              @Valid @RequestBody CommitRequest request) {
        return ApiResponse.ok(importService.commit(bookId, me.id(), request));
    }

    @Operation(summary = "내 가져오기 기록", description = "이 가계부에서 내가 가져온 최근 20개 묶음")
    @GetMapping
    public ApiResponse<List<BatchResponse>> history(@CurrentUser AuthUser me, @PathVariable Long bookId) {
        return ApiResponse.ok(importService.history(bookId, me.id()));
    }

    @Operation(summary = "가져오기 되돌리기", description = "묶음의 거래를 지운다. 정산에 포함된 거래는 남긴다")
    @DeleteMapping("/{batchId}")
    public ApiResponse<RevertResponse> revert(@CurrentUser AuthUser me, @PathVariable Long bookId,
                                              @PathVariable Long batchId) {
        return ApiResponse.ok(importService.revert(bookId, batchId, me.id()));
    }
}
