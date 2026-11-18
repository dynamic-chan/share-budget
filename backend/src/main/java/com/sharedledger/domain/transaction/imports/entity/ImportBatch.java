package com.sharedledger.domain.transaction.imports.entity;

import java.time.Instant;

import com.sharedledger.domain.book.entity.Book;
import com.sharedledger.domain.user.entity.User;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 한 번에 가져온 거래 묶음 (D-35). 원본 파일은 저장하지 않고 파일 이름·건수만 남긴다.
 * 가져온 사람만 보고 되돌릴 수 있다.
 */
@Getter
@Entity
@Table(name = "import_batches")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ImportBatch {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "book_id", nullable = false)
    private Book book;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ImportSource source;

    @Column(name = "file_name", length = 200)
    private String fileName;

    @Column(name = "row_count", nullable = false)
    private int rowCount;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "reverted_at")
    private Instant revertedAt;

    public static ImportBatch start(Book book, User user, ImportSource source, String fileName, Instant now) {
        ImportBatch batch = new ImportBatch();
        batch.book = book;
        batch.user = user;
        batch.source = source;
        batch.fileName = fileName;
        batch.createdAt = now;
        return batch;
    }

    public void complete(int rowCount) {
        this.rowCount = rowCount;
    }

    public boolean isReverted() {
        return revertedAt != null;
    }

    public void revert(Instant now) {
        this.revertedAt = now;
    }
}
