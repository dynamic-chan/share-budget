package com.sharedledger.domain.book.dto;

import com.sharedledger.domain.book.entity.MemberRole;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** 가계부·구성원 요청 DTO 모음 */
public final class BookRequests {

    private static final String COLOR_PATTERN = "^#[0-9A-Fa-f]{6}$";
    private static final String COLOR_MESSAGE = "색상은 #RRGGBB 형식이어야 합니다.";

    private BookRequests() {
    }

    public record Create(
            @NotBlank(message = "가계부 이름을 입력해 주세요.")
            @Size(max = 50, message = "가계부 이름은 50자 이하로 입력해 주세요.")
            String name,

            @Size(max = 255, message = "설명은 255자 이하로 입력해 주세요.")
            String description,

            @Pattern(regexp = COLOR_PATTERN, message = COLOR_MESSAGE)
            String color
    ) {
    }

    public record Update(
            @NotBlank(message = "가계부 이름을 입력해 주세요.")
            @Size(max = 50, message = "가계부 이름은 50자 이하로 입력해 주세요.")
            String name,

            @Size(max = 255, message = "설명은 255자 이하로 입력해 주세요.")
            String description,

            @Pattern(regexp = COLOR_PATTERN, message = COLOR_MESSAGE)
            String color
    ) {
    }

    public record ChangeRole(@NotNull(message = "권한을 선택해 주세요.") MemberRole role) {
    }
}
