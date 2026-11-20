-- =============================================================================
-- V8: 상세 예산 — 구성원별 예산(부담액 기준)과 매달 이어지는 예산 (D-41)
--  - budgets.member_id: 공유 가계부 구성원별 한 달 부담액 예산. 카테고리 예산과 함께 쓰지 않는다
--  - budget_months: 예산을 직접 정한 달. 정하지 않은 달은 가장 최근에 정한 달의 예산을 이어받는다.
--    "이번 달부터 예산 없음"은 예산 행 없이 이 표에만 남긴다
--  - 이전 버전 서버와 함께 써도 되도록 컬럼·표 추가만 한다
-- =============================================================================

-- -----------------------------------------------------------------------------
-- budgets.member_id — 구성원별 예산 (NULL = 가계부 전체·카테고리 예산)
-- -----------------------------------------------------------------------------
ALTER TABLE budgets ADD COLUMN member_id BIGINT;
ALTER TABLE budgets ADD CONSTRAINT fk_budgets_member FOREIGN KEY (member_id) REFERENCES users (id);
ALTER TABLE budgets ADD CONSTRAINT ck_budgets_target CHECK (category_id IS NULL OR member_id IS NULL);
COMMENT ON COLUMN budgets.member_id IS '구성원별 예산의 대상 사용자 (공유 가계부, 그 달 부담액 기준, D-41)';

DROP INDEX uk_budgets_book_month_category;
CREATE UNIQUE INDEX uk_budgets_book_month_target ON budgets (book_id, budget_month, COALESCE(category_id, 0), COALESCE(member_id, 0));

-- -----------------------------------------------------------------------------
-- budget_months — 예산을 직접 정한 달 (빈 예산 포함)
-- -----------------------------------------------------------------------------
CREATE TABLE budget_months (
    book_id       BIGINT       NOT NULL,
    budget_month  DATE         NOT NULL,
    set_by        BIGINT       NOT NULL,
    set_at        TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT pk_budget_months PRIMARY KEY (book_id, budget_month),
    CONSTRAINT fk_budget_months_book FOREIGN KEY (book_id) REFERENCES books (id),
    CONSTRAINT fk_budget_months_user FOREIGN KEY (set_by) REFERENCES users (id),
    CONSTRAINT ck_budget_months_month CHECK (EXTRACT(DAY FROM budget_month) = 1)
);
COMMENT ON TABLE budget_months IS '예산을 직접 정한 달 (D-41). 없는 달은 그 이전 가장 최근 달의 예산을 이어받는다';

-- 지금까지 예산을 둔 달은 직접 정한 달로 옮긴다
INSERT INTO budget_months (book_id, budget_month, set_by, set_at)
SELECT b.book_id, b.budget_month, MIN(b.created_by), MAX(b.updated_at)
FROM budgets b
GROUP BY b.book_id, b.budget_month;
