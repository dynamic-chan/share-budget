package com.sharedledger.support;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.sharedledger.global.error.BusinessException;
import com.sharedledger.global.error.ErrorCode;
import com.sharedledger.global.response.ApiResponse;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

/** 공통 예외 처리·응답 형식 검증 전용 컨트롤러 (테스트 클래스패스에만 존재) */
@RestController
@RequestMapping("/api/v1/test-support")
public class TestSupportController {

    record SampleRequest(
            @NotBlank(message = "이름을 입력해 주세요.") String name,
            @NotBlank(message = "이메일을 입력해 주세요.") @Email(message = "이메일 형식이 올바르지 않습니다.") String email) {
    }

    @PostMapping("/validate")
    public ApiResponse<Void> validate(@Valid @RequestBody SampleRequest request) {
        return ApiResponse.ok();
    }

    @GetMapping("/business-error")
    public ApiResponse<Void> businessError() {
        throw new BusinessException(ErrorCode.FORBIDDEN);
    }

    @GetMapping("/unexpected-error")
    public ApiResponse<Void> unexpectedError() {
        throw new IllegalStateException("internal detail that must not leak");
    }
}
