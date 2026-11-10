package com.sharedledger.domain.system;

import java.time.Instant;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.sharedledger.global.response.ApiResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

/** 프론트엔드 ↔ 백엔드 연결 확인용 공개 API */
@Tag(name = "System")
@RestController
@RequestMapping("/api/v1/system")
public class PingController {

    @Operation(summary = "연결 확인", security = {})
    @GetMapping("/ping")
    public ApiResponse<PingResponse> ping() {
        return ApiResponse.ok(new PingResponse("ok", Instant.now()));
    }

    public record PingResponse(String status, Instant serverTime) {
    }
}
