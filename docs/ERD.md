# ERD

PostgreSQL 17 · 스키마 `ledger`. 컬럼 상세·인덱스는 [DATABASE.md](DATABASE.md) 참고.
공통 컬럼(`created_at`, `updated_at`, `deleted_at`)은 다이어그램에서 생략한다.

## 1. 핵심 도메인 (MVP)

```mermaid
erDiagram
    users ||--o{ books : "owns (owner_id)"
    users ||--o{ book_members : "joins"
    books ||--o{ book_members : "has"
    books ||--o{ book_invitations : "issues"
    users ||--o{ book_invitations : "invites / invited"

    books ||--o{ transactions : "records"
    users ||--o{ transactions : "author_id"
    users ||--o{ transactions : "payer_id"
    categories |o--o{ transactions : "classifies"
    payment_methods |o--o{ transactions : "paid by"
    transactions ||--o{ transaction_shares : "split into"
    users ||--o{ transaction_shares : "bears"

    books |o--o{ categories : "custom (NULL=system)"
    books |o--o{ payment_methods : "custom (NULL=system)"
    books ||--o{ budgets : "plans"
    categories |o--o{ budgets : "per category (NULL=total)"

    books ||--o{ settlements : "settles"
    settlements |o--o{ settlements : "previous_settlement_id"
    settlements ||--o{ settlement_members : "balances"
    settlements ||--o{ settlement_items : "transfers"
    settlements ||--o{ settlement_transactions : "snapshot"
    settlements |o--o{ transactions : "locks (settlement_id)"

    users {
        bigint id PK
        varchar email UK "partial: deleted_at IS NULL"
        varchar password_hash
        varchar nickname
        varchar role "USER|SYSTEM_ADMIN"
        varchar status "ACTIVE|WITHDRAWN"
    }
    books {
        bigint id PK
        varchar type "PERSONAL|SHARED"
        varchar name
        bigint owner_id FK
        varchar currency
        varchar color
    }
    book_members {
        bigint id PK
        bigint book_id FK "UK(book_id,user_id)"
        bigint user_id FK
        varchar role "ADMIN|MEMBER"
        varchar status "ACTIVE|LEFT|REMOVED"
        bigint invitation_id FK
    }
    book_invitations {
        bigint id PK
        bigint book_id FK
        bigint inviter_id FK
        varchar invite_type "CODE|USER"
        varchar code UK
        bigint invitee_user_id FK
        varchar status
        timestamptz expires_at
    }
    transactions {
        bigint id PK
        bigint book_id FK
        varchar type "INCOME|EXPENSE"
        varchar visibility "PRIVATE|BOOK"
        varchar title
        numeric amount "15,2"
        date transaction_date
        bigint category_id FK
        bigint payment_method_id FK
        bigint payer_id FK
        bigint author_id FK
        varchar share_type "EQUAL|RATIO|AMOUNT"
        bigint settlement_id FK "lock"
        bigint version
    }
    transaction_shares {
        bigint id PK
        bigint transaction_id FK "UK(tx,user)"
        bigint user_id FK
        numeric share_ratio "7,4"
        numeric share_amount "15,2"
    }
    categories {
        bigint id PK
        bigint book_id FK "NULL=system"
        bigint parent_id FK "세부 항목의 상위 (V7)"
        varchar type
        varchar name
    }
    payment_methods {
        bigint id PK
        bigint book_id FK "NULL=system"
        varchar kind
        varchar name
    }
    budgets {
        bigint id PK
        bigint book_id FK
        date budget_month
        bigint category_id FK "NULL=total"
        bigint member_id FK "V8, 구성원별"
        numeric amount
    }
    settlements {
        bigint id PK
        bigint book_id FK
        bigint requester_id FK
        date period_start
        date period_end
        varchar status "REQUESTED|COMPLETED|CANCELED"
        numeric total_amount
        bigint previous_settlement_id FK
    }
    settlement_members {
        bigint id PK
        bigint settlement_id FK
        bigint user_id FK
        numeric paid_amount
        numeric burden_amount
        numeric balance
    }
    settlement_items {
        bigint id PK
        bigint settlement_id FK
        bigint from_user_id FK
        bigint to_user_id FK
        numeric amount
    }
    settlement_transactions {
        bigint id PK
        bigint settlement_id FK
        bigint transaction_id FK
        varchar title
        numeric amount
        bigint payer_id FK
        jsonb shares
    }
```

## 2. 인증·지원·확장

```mermaid
erDiagram
    users ||--o{ refresh_tokens : "issues"
    users ||--o{ password_reset_tokens : "requests"
    users ||--o{ user_social_accounts : "logs in with"
    users ||--|| user_settings : "has"
    books |o--o{ user_settings : "default_book_id"
    users ||--o{ audit_logs : "actor"
    books |o--o{ audit_logs : "scope"
    users ||--o{ notifications : "receives"
    transactions ||--o{ attachments : "receipt"
    books ||--o{ recurring_transactions : "schedules"
    recurring_transactions |o--o{ transactions : "generates"

    refresh_tokens {
        bigint id PK
        bigint user_id FK
        varchar token_hash UK "SHA-256"
        uuid family_id
        timestamptz expires_at
        timestamptz revoked_at
    }
    password_reset_tokens {
        bigint id PK
        bigint user_id FK
        varchar token_hash UK "SHA-256, 30분 1회용"
        timestamptz expires_at
        timestamptz used_at
    }
    user_social_accounts {
        bigint id PK
        bigint user_id FK "UK(user_id, provider)"
        varchar provider "KAKAO, GOOGLE"
        varchar provider_user_id "UK(provider, provider_user_id)"
        varchar email "참고용"
        timestamptz linked_at
    }
    user_settings {
        bigint user_id PK
        bigint default_book_id FK
        varchar theme
    }
    audit_logs {
        bigint id PK
        bigint actor_id FK
        bigint book_id FK
        varchar action
        varchar target_type
        bigint target_id
        jsonb detail
    }
    notifications {
        bigint id PK
        bigint user_id FK
        varchar type
        timestamptz read_at
    }
    attachments {
        bigint id PK
        bigint transaction_id FK
        varchar storage_key
    }
    recurring_transactions {
        bigint id PK
        bigint book_id FK
        varchar frequency
        date next_run_date
    }
```

## 2-1. 거래내역 가져오기 (V6, D-35·D-36)

```mermaid
erDiagram
    books ||--o{ import_batches : "imports into"
    users ||--o{ import_batches : "imported by"
    import_batches |o--o{ transactions : "import_batch_id"
    users ||--o{ merchant_category_rules : "learns"
    books ||--o{ merchant_category_rules : "scope"
    categories ||--o{ merchant_category_rules : "suggests"

    import_batches {
        bigint id PK
        bigint book_id FK
        bigint user_id FK "본인만 조회·되돌리기"
        varchar source "FILE, TEXT"
        varchar file_name "표시용, 파일은 저장 안 함"
        int row_count
        timestamptz reverted_at
    }
    merchant_category_rules {
        bigint id PK
        bigint user_id FK "UK(user_id, book_id, merchant_key)"
        bigint book_id FK
        varchar merchant_key "정규화한 가맹점"
        bigint category_id FK
    }
```
`transactions.import_fingerprint` — UK(book_id, author_id, import_fingerprint) WHERE deleted_at IS NULL.

## 2-2. 카테고리 관리 (V7, D-40)

```mermaid
erDiagram
    categories |o--o{ categories : "parent_id (세부 항목, 2단계)"
    books ||--o{ book_hidden_categories : "hides"
    categories ||--o{ book_hidden_categories : "system only"
    users ||--o{ book_hidden_categories : "hidden_by"

    book_hidden_categories {
        bigint book_id PK "FK"
        bigint category_id PK "FK, 기본 카테고리만"
        bigint hidden_by FK
        timestamptz created_at
    }
```
세부 항목은 가계부별 사용자 정의로만 만든다(`ck_categories_parent_custom`). 이름 중복은 같은 상위 안에서만 금지 — UK(book_id, type, COALESCE(parent_id,0), name).

## 2-3. 상세 예산 (V8, D-41)

```mermaid
erDiagram
    users |o--o{ budgets : "member_id (구성원별, 부담액 기준)"
    books ||--o{ budget_months : "직접 정한 달"
    users ||--o{ budget_months : "set_by"

    budget_months {
        bigint book_id PK "FK"
        date budget_month PK "월 1일"
        bigint set_by FK
        timestamptz set_at
    }
```
예산 행은 직접 정한 달에만 둔다. `budget_months` 가 없는 달은 그 이전 가장 최근에 정한 달의 예산을 쓴다. 구성원별 예산은 카테고리와 함께 쓰지 않는다(`ck_budgets_target`).

## 3. 핵심 흐름

### 거래 가시성
```
요청자 → [book_members: ACTIVE 구성원?] ─아니오→ 404
                    │예
                    ▼
     transactions WHERE book_id=? AND deleted_at IS NULL
                    AND (visibility='BOOK' OR author_id=요청자)
```

### 정산 생성
```
기간 내 (book_id, EXPENSE, visibility=BOOK, settlement_id IS NULL, deleted_at IS NULL) 거래 FOR UPDATE
  → 구성원별 paid(Σamount by payer) / burden(Σshare_amount by user)
  → balance = paid − burden  (Σbalance = 0 검증)
  → 탐욕적 상계로 settlement_items 생성
  → settlement_transactions 스냅샷 저장
  → transactions.settlement_id = 신규 정산 id   ← 모두 하나의 DB 트랜잭션
정산 취소 → status=CANCELED, transactions.settlement_id = NULL (스냅샷·항목은 보존)
```

### 명세서 가져오기
```
미리보기(파일은 메모리에서만 읽고 버림, DB 트랜잭션 없음)
  → 열 자동 인식(안 되면 사용자가 열 지정) → 행 파싱(취소·환불·읽지 못함 구분)
  → 행 지문 = SHA-256(가계부|날짜|금액|유형|정규화 내용|파일 안 순번)
  → 내 지문과 같으면 IMPORTED, 보이는 거래(BOOK 또는 내 것)와 날짜·금액·유형·내용이 같으면 DUPLICATE
등록 → 지문 재계산·이미 있는 지문 건너뜀 → import_batches 1행 + 거래·부담액(일반 거래 검증 그대로) → 가맹점 규칙 갱신
       ← 모두 하나의 DB 트랜잭션
되돌리기 → 묶음 거래 FOR UPDATE → 정산에 묶이지 않은 거래만 소프트 삭제, reverted_at 기록
```
