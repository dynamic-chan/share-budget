package com.sharedledger.domain.paymentmethod.controller;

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

import com.sharedledger.domain.paymentmethod.dto.PaymentMethodDtos.PaymentMethodResponse;
import com.sharedledger.domain.paymentmethod.dto.PaymentMethodDtos.SaveRequest;
import com.sharedledger.domain.paymentmethod.service.PaymentMethodService;
import com.sharedledger.global.response.ApiResponse;
import com.sharedledger.global.security.AuthUser;
import com.sharedledger.global.security.CurrentUser;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@Tag(name = "Payment methods", description = "결제 수단 (시스템 기본 + 가계부별)")
@RestController
@RequestMapping("/api/v1/books/{bookId}/payment-methods")
@RequiredArgsConstructor
public class PaymentMethodController {

    private final PaymentMethodService paymentMethodService;

    @Operation(summary = "사용 가능한 결제 수단")
    @GetMapping
    public ApiResponse<List<PaymentMethodResponse>> list(@CurrentUser AuthUser me, @PathVariable Long bookId) {
        return ApiResponse.ok(paymentMethodService.list(bookId, me.id()));
    }

    @Operation(summary = "결제 수단 추가 (ADMIN)")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<PaymentMethodResponse> create(@CurrentUser AuthUser me, @PathVariable Long bookId,
                                                     @Valid @RequestBody SaveRequest request) {
        return ApiResponse.ok(paymentMethodService.create(bookId, me.id(), request));
    }

    @Operation(summary = "결제 수단 수정 (ADMIN, 가계부 추가분만)")
    @PatchMapping("/{methodId}")
    public ApiResponse<PaymentMethodResponse> update(@CurrentUser AuthUser me, @PathVariable Long bookId,
                                                     @PathVariable Long methodId, @Valid @RequestBody SaveRequest request) {
        return ApiResponse.ok(paymentMethodService.update(bookId, methodId, me.id(), request));
    }

    @Operation(summary = "결제 수단 삭제 (ADMIN, 가계부 추가분만, 소프트)")
    @DeleteMapping("/{methodId}")
    public ApiResponse<Void> delete(@CurrentUser AuthUser me, @PathVariable Long bookId, @PathVariable Long methodId) {
        paymentMethodService.delete(bookId, methodId, me.id());
        return ApiResponse.ok();
    }
}
