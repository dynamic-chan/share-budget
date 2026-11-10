package com.sharedledger.domain.book.dto;

import java.time.Instant;

import com.sharedledger.domain.book.entity.BookMember;
import com.sharedledger.domain.book.entity.MemberRole;

/**
 * 구성원. 다른 구성원의 이메일 등 개인정보는 노출하지 않고 닉네임만 보여준다.
 */
public record MemberResponse(Long memberId, Long userId, String nickname, MemberRole role, Instant joinedAt, boolean me) {

    public static MemberResponse of(BookMember member, Long currentUserId) {
        return new MemberResponse(member.getId(), member.getUser().getId(), member.getUser().getNickname(),
                member.getRole(), member.getJoinedAt(), member.getUser().getId().equals(currentUserId));
    }
}
