package com.sharedledger.domain.paymentmethod.dto;

import com.sharedledger.domain.paymentmethod.entity.PaymentMethod;
import com.sharedledger.domain.paymentmethod.entity.PaymentMethodKind;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public final class PaymentMethodDtos {

    private PaymentMethodDtos() {
    }

    public record PaymentMethodResponse(Long id, PaymentMethodKind kind, String name, int sortOrder, boolean system) {
        public static PaymentMethodResponse from(PaymentMethod p) {
            return new PaymentMethodResponse(p.getId(), p.getKind(), p.getName(), p.getSortOrder(), p.isSystem());
        }
    }

    public record SaveRequest(
            @NotNull(message = "결제 수단 종류를 선택해 주세요.") PaymentMethodKind kind,
            @NotBlank(message = "이름을 입력해 주세요.") @Size(max = 30, message = "30자 이하로 입력해 주세요.") String name,
            @Min(0) @Max(9999) Integer sortOrder
    ) {
    }
}
