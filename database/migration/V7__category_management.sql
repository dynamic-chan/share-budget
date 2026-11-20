-- =============================================================================
-- V7: 카테고리 관리 — 세부 항목(2단계)과 가계부별 기본 카테고리 숨기기 (D-40)
--  - 세부 항목은 가계부별 사용자 정의로만 만든다(book_id 필수). 상위는 시스템 공통 또는 같은 가계부의 최상위 카테고리
--  - 숨기기는 화면의 고르기 목록에서만 빼는 가계부별 설정이다. 이미 그 카테고리로 기록한 거래·예산은 그대로 둔다
-- =============================================================================

-- -----------------------------------------------------------------------------
-- categories.parent_id — 세부 항목의 상위 카테고리 (NULL = 최상위)
--  - 깊이는 2단계까지(상위의 상위 없음)는 서비스에서 검증한다
-- -----------------------------------------------------------------------------
ALTER TABLE categories ADD COLUMN parent_id BIGINT;
ALTER TABLE categories ADD CONSTRAINT fk_categories_parent FOREIGN KEY (parent_id) REFERENCES categories (id);
ALTER TABLE categories ADD CONSTRAINT ck_categories_parent_custom CHECK (parent_id IS NULL OR book_id IS NOT NULL);
ALTER TABLE categories ADD CONSTRAINT ck_categories_parent_self CHECK (parent_id IS NULL OR parent_id <> id);
CREATE INDEX ix_categories_parent ON categories (parent_id);
COMMENT ON COLUMN categories.parent_id IS '세부 항목의 상위 카테고리(NULL = 최상위). 세부 항목은 가계부별로만 만든다 (D-40)';

-- 이름 중복은 같은 상위 안에서만 막는다 (예: 식비>기타, 교통>기타 허용)
DROP INDEX uk_categories_book_name;
CREATE UNIQUE INDEX uk_categories_book_name ON categories (book_id, type, COALESCE(parent_id, 0), name)
    WHERE book_id IS NOT NULL AND deleted_at IS NULL;

-- -----------------------------------------------------------------------------
-- book_hidden_categories — 가계부에서 숨긴 기본(시스템) 카테고리
-- -----------------------------------------------------------------------------
CREATE TABLE book_hidden_categories (
    book_id      BIGINT       NOT NULL,
    category_id  BIGINT       NOT NULL,
    hidden_by    BIGINT       NOT NULL,
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT pk_book_hidden_categories PRIMARY KEY (book_id, category_id),
    CONSTRAINT fk_book_hidden_categories_book FOREIGN KEY (book_id) REFERENCES books (id),
    CONSTRAINT fk_book_hidden_categories_category FOREIGN KEY (category_id) REFERENCES categories (id),
    CONSTRAINT fk_book_hidden_categories_user FOREIGN KEY (hidden_by) REFERENCES users (id)
);
COMMENT ON TABLE book_hidden_categories IS '가계부별로 숨긴 기본 카테고리 (D-40). 고르기 목록에서만 빠지고 기록·통계는 그대로';
