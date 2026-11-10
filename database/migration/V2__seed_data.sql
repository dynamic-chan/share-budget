-- =============================================================================
-- V2: 초기 데이터 — 시스템 공통 카테고리, 기본 결제 수단 (book_id IS NULL)
-- 목록 근거: docs/DATABASE.md §5. icon 은 프론트 아이콘 키, color 는 STEP 5~6 디자인 확정 시 채운다(D-25)
-- =============================================================================

INSERT INTO categories (book_id, type, name, icon, sort_order) VALUES
    (NULL, 'EXPENSE', '식비',        'food',        10),
    (NULL, 'EXPENSE', '카페·간식',   'cafe',        20),
    (NULL, 'EXPENSE', '장보기',      'grocery',     30),
    (NULL, 'EXPENSE', '생활용품',    'household',   40),
    (NULL, 'EXPENSE', '주거·관리비', 'home',        50),
    (NULL, 'EXPENSE', '통신',        'phone',       60),
    (NULL, 'EXPENSE', '교통',        'transit',     70),
    (NULL, 'EXPENSE', '자동차',      'car',         80),
    (NULL, 'EXPENSE', '의료·건강',   'health',      90),
    (NULL, 'EXPENSE', '문화·여가',   'leisure',    100),
    (NULL, 'EXPENSE', '여행',        'travel',     110),
    (NULL, 'EXPENSE', '쇼핑',        'shopping',   120),
    (NULL, 'EXPENSE', '경조사·선물', 'gift',       130),
    (NULL, 'EXPENSE', '교육',        'education',  140),
    (NULL, 'EXPENSE', '반려동물',    'pet',        150),
    (NULL, 'EXPENSE', '보험',        'insurance',  160),
    (NULL, 'EXPENSE', '기타',        'etc',        999),
    (NULL, 'INCOME',  '급여',        'salary',      10),
    (NULL, 'INCOME',  '부수입',      'side',        20),
    (NULL, 'INCOME',  '용돈',        'allowance',   30),
    (NULL, 'INCOME',  '상여',        'bonus',       40),
    (NULL, 'INCOME',  '금융수입',    'finance',     50),
    (NULL, 'INCOME',  '환급',        'refund',      60),
    (NULL, 'INCOME',  '기타',        'etc',        999);

INSERT INTO payment_methods (book_id, kind, name, sort_order) VALUES
    (NULL, 'CASH',          '현금',     10),
    (NULL, 'CHECK_CARD',    '체크카드', 20),
    (NULL, 'CREDIT_CARD',   '신용카드', 30),
    (NULL, 'BANK_TRANSFER', '계좌이체', 40);
