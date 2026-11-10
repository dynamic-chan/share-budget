package com.sharedledger.global.entity;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.MappedSuperclass;
import lombok.Getter;

/**
 * 소프트 삭제 대상 엔티티의 공통 컬럼. 조회 시 반드시 {@code deleted_at IS NULL} 조건을 적용한다.
 */
@Getter
@MappedSuperclass
public abstract class SoftDeletableEntity extends BaseTimeEntity {

    @Column(name = "deleted_at")
    private Instant deletedAt;

    public boolean isDeleted() {
        return deletedAt != null;
    }

    public void markDeleted(Instant now) {
        if (this.deletedAt == null) {
            this.deletedAt = now;
        }
    }
}
