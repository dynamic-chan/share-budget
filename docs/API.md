# API 설계

- Base URL: `/api/v1`
- 형식: JSON (UTF-8), 날짜 `YYYY-MM-DD`, 월 `YYYY-MM`, 일시 ISO-8601(UTC, `Z`)
- 금액: JSON **숫자**로 주고받고 서버는 `BigDecimal` 로 처리. 응답은 끝자리 0 을 뺀 일반 표기(`5001`, `33.3333`). MVP 는 원 단위 정수만 허용(D-11)
- 문서: Swagger UI `/swagger-ui/index.html`, OpenAPI `/v3/api-docs` (운영 환경에서는 비활성화 가능)
- 상태: ✅ 구현 완료 / ⬜ 미구현. STEP 진행 시 갱신한다.

## 1. 공통 응답 형식

성공
```json
{ "success": true, "data": { }, "error": null }
```
실패
```json
{
  "success": false,
  "data": null,
  "error": {
    "code": "VALIDATION_FAILED",
    "message": "입력값을 확인해 주세요.",
    "fieldErrors": [ { "field": "email", "message": "이메일 형식이 올바르지 않습니다." } ]
  }
}
```
페이지 응답(`data`)
```json
{ "content": [], "page": 0, "size": 20, "totalElements": 0, "totalPages": 0, "hasNext": false }
```

## 2. 인증·권한

- `Authorization: Bearer {accessToken}` (Access Token 30분)
- Refresh Token: `HttpOnly; Secure; SameSite=Strict; Path=/api/v1/auth` 쿠키(14일), 사용 시마다 회전 (D-20)
- 공개 API(인증 불필요): `POST /auth/signup`, `GET /auth/email-availability`, `POST /auth/login`, `POST /auth/refresh`, `POST /auth/logout`, `GET /system/ping`, Swagger, Actuator health
- Refresh Token 회전: 사용할 때마다 새 쿠키 발급. 회전된 토큰이 30초 안에 다시 오면 `REFRESH_TOKEN_ROTATED`(쿠키 유지, 프론트가 1회 재시도), 30초 이후면 탈취로 보고 같은 계열 전체 폐기 → `INVALID_REFRESH_TOKEN`
- 가계부 하위 API(`/books/{bookId}/**`)는 모두 **ACTIVE 구성원 검증** 후 처리. 비구성원 → `404 BOOK_NOT_FOUND`
- 표기: 🔓 공개 · 👤 로그인 · 👥 구성원 · 🛡 ADMIN

## 3. 오류 코드

| HTTP | code | 상황 |
|---|---|---|
| 400 | VALIDATION_FAILED | Bean Validation 실패 |
| 400 | INVALID_REQUEST | 형식 오류, 파라미터 누락 |
| 400 | SHARE_AMOUNT_MISMATCH | 부담액 합계 ≠ 거래 금액 |
| 401 | UNAUTHORIZED | 토큰 없음·만료·위조 |
| 401 | INVALID_CREDENTIALS | 이메일/비밀번호 불일치 (없는 이메일도 같은 응답) |
| 401 | INVALID_REFRESH_TOKEN | Refresh 쿠키 없음·만료·폐기·탈취 감지 (쿠키 삭제) |
| 401 | REFRESH_TOKEN_ROTATED | 다른 탭이 방금 회전시킴 (쿠키 유지, 재시도) |
| 400 | PASSWORD_MISMATCH | 현재 비밀번호 불일치 (비밀번호 변경·탈퇴) |
| 400 | SAME_AS_CURRENT_PASSWORD | 새 비밀번호 = 현재 비밀번호 |
| 400 | PASSWORD_RESET_TOKEN_INVALID | 비밀번호 재설정 링크가 없음·만료(30분)·이미 사용됨 (D-31) |
| 409 | ADMIN_TRANSFER_REQUIRED | 다른 구성원이 있는 공유 가계부의 유일 ADMIN 탈퇴 (D-13) |
| 403 | FORBIDDEN | 권한 부족(예: MEMBER가 ADMIN 기능 호출) |
| 404 | NOT_FOUND / BOOK_NOT_FOUND / TRANSACTION_NOT_FOUND | 없음 **또는 접근 권한 없음** |
| 409 | DUPLICATE_EMAIL | 이메일 중복 |
| 409 | ALREADY_MEMBER | 이미 참여 중 |
| 409 | TRANSACTION_LOCKED_BY_SETTLEMENT | 정산 포함 거래 수정·삭제 |
| 409 | LAST_ADMIN | 마지막 ADMIN 나가기/강등 |
| 409 | CONCURRENT_MODIFICATION | 낙관적 락 충돌 |
| 429 | LOGIN_TEMPORARILY_LOCKED | 로그인 실패 반복으로 일시 잠금 (D-29). `Retry-After` 헤더(초), 메시지에 남은 시간 |
| 429 | TOO_MANY_REQUESTS | IP 별 인증 API 호출 한도 초과 (D-29, 재설정 요청·확인 포함 D-31). `Retry-After` 헤더 |
| 410 | INVITATION_EXPIRED | 초대 만료·회수·사용 횟수 소진·응답 완료·가계부 삭제 |
| 404 | INVITATION_NOT_FOUND | 없는 코드 또는 남에게 보낸 USER 초대 |
| 404 | INVITEE_NOT_FOUND | USER 초대 대상 이메일 미가입 |
| 404 | MEMBER_NOT_FOUND | 해당 가계부의 활성 구성원이 아님 |
| 400 | PERSONAL_BOOK_RESTRICTED | 개인 가계부 초대·나가기·삭제 |
| 400 | CANNOT_TARGET_SELF | 자기 자신 제외 |
| 400 | PRIVATE_NOT_ALLOWED_IN_SHARED_BOOK | 공유 가계부에 나만 보기(PRIVATE) 거래를 새로 만들거나 공개 거래를 PRIVATE 로 바꿈 (D-34) |
| 400 | NOT_MOVABLE_TRANSACTION | 내 PRIVATE 거래가 아닌 것(공개 거래)을 개인 가계부로 옮기려 함 (D-34) |
| 409 | ALREADY_INVITED | 대기 중인 USER 초대가 이미 있음 |
| 500 | INTERNAL_ERROR | 서버 오류(상세 미노출) |

## 4. 엔드포인트

### 4.1 시스템
| 상태 | 메서드 | 경로 | 권한 | 설명 |
|---|---|---|---|---|
| ✅ | GET | /system/ping | 🔓 | 연결 확인 (STEP 1) |

### 4.2 인증 (F01)
| 상태 | 메서드 | 경로 | 권한 | 설명 |
|---|---|---|---|---|
| ✅ | POST | /auth/signup | 🔓 | 회원가입 `{email, password, nickname, agreedToTerms}` + 개인 가계부·ADMIN 구성원·설정 자동 생성 → 201, 로그인 응답과 동일(바로 로그인). `agreedToTerms=true` 필수, 동의 버전·시각 저장 (D-32) |
| ✅ | GET | /auth/email-availability?email= | 🔓 | 이메일 중복 확인 (대소문자 무시) |
| ✅ | POST | /auth/login | 🔓 | 로그인 → `{accessToken, tokenType, expiresIn, user}` + Refresh 쿠키 |
| ✅ | POST | /auth/refresh | 🔓(cookie) | 토큰 재발급(회전) |
| ✅ | POST | /auth/logout | 🔓(cookie) | 현재 기기 Refresh Token 폐기, 쿠키 삭제 (Access 만료 상태에서도 가능) |
| ✅ | POST | /auth/password-reset/request | 🔓 | `{email}` 재설정 메일 요청 → **가입 여부와 관계없이 200**. 메일은 커밋 후 비동기 발송, 같은 계정 60초 간격·시간당 5회 (D-31) |
| ✅ | POST | /auth/password-reset/confirm | 🔓 | `{token, newPassword}` → 200 + Refresh 쿠키 삭제. 30분 1회용. 성공 시 남은 링크·모든 기기 로그인 폐기, 로그인 잠금 해제 (D-31) |

### 4.3 사용자 (F01)
| 상태 | 메서드 | 경로 | 권한 | 설명 |
|---|---|---|---|---|
| ✅ | GET | /users/me | 👤 | 내 정보(+개인 가계부 id) |
| ✅ | PATCH | /users/me | 👤 | 프로필(닉네임) 수정 |
| ✅ | PATCH | /users/me/password | 👤 | 비밀번호 변경(현재 비밀번호 확인, 전체 Refresh Token 폐기, 현재 기기에 새 세션 발급) |
| ✅ | DELETE | /users/me | 👤 | 회원 탈퇴 `{password}` (D-13) |
| ✅ | GET / PATCH | /users/me/settings | 👤 | 사용자 설정 (기본 가계부 변경은 STEP 4) |
| ✅ | GET | /users/me/invitations | 👤 | 받은 초대 목록 (USER 초대, 만료 제외) |

### 4.4 가계부 (F02, F11)
| 상태 | 메서드 | 경로 | 권한 | 설명 |
|---|---|---|---|---|
| ✅ | GET | /books | 👤 | 내 가계부 목록 — 개인 먼저, `{id,type,name,description,color,currency,myRole,memberCount,createdAt}` |
| ✅ | POST | /books | 👤 | 공유 가계부 생성(생성자 ADMIN) → 201 |
| ✅ | GET | /books/{bookId} | 👥 | 상세(내 권한 포함) |
| ✅ | PATCH | /books/{bookId} | 🛡 | 이름·설명·색상 수정 (개인 가계부도 이름 변경 가능) |
| ✅ | DELETE | /books/{bookId} | 🛡 | 공유 가계부 삭제(소프트) + 남은 초대 회수. 개인 가계부 삭제 불가 |

### 4.5 구성원
| 상태 | 메서드 | 경로 | 권한 | 설명 |
|---|---|---|---|---|
| ✅ | GET | /books/{bookId}/members | 👥 | 구성원 목록 — 관리자 먼저, 닉네임만(이메일 비노출), `me` 플래그 |
| ✅ | PATCH | /books/{bookId}/members/{memberId}/role | 🛡 | 권한 변경 `{role}` — 마지막 ADMIN 강등 시 409 LAST_ADMIN (D-10) |
| ✅ | DELETE | /books/{bookId}/members/{memberId} | 🛡 | 구성원 제외(REMOVED). 자기 자신은 400 CANNOT_TARGET_SELF |
| ✅ | DELETE | /books/{bookId}/members/me | 👥 | 가계부 나가기(LEFT). 마지막 ADMIN+다른 구성원 → 409, 마지막 구성원 → 가계부 삭제 (D-26) |

### 4.6 초대 (D-12)
| 상태 | 메서드 | 경로 | 권한 | 설명 |
|---|---|---|---|---|
| ✅ | POST | /books/{bookId}/invitations | 🛡 | 초대 생성 `{type: CODE\|USER, email?, maxUses?(1~100), expiresInDays?(1~30, 기본 7)}` → code (링크는 프론트가 `/invite/{code}` 로 구성) |
| ✅ | GET | /books/{bookId}/invitations | 🛡 | 사용 가능한 초대 목록 (PENDING·미만료) |
| ✅ | DELETE | /books/{bookId}/invitations/{invitationId} | 🛡 | 초대 회수 |
| ✅ | GET | /invitations/{code} | 👤 | 초대 미리보기(가계부명, 초대자, 구성원 수, alreadyMember). 코드는 대소문자·하이픈·공백 무시 |
| ✅ | POST | /invitations/{code}/accept | 👤 | 수락 → MEMBER 로 등록(예전 구성원은 같은 행 재활성화), 가계부 정보 반환 |
| ✅ | POST | /invitations/{code}/decline | 👤 | 거절(USER 초대만, CODE 는 400) |

### 4.7 카테고리·결제 수단 (F10)
| 상태 | 메서드 | 경로 | 권한 | 설명 |
|---|---|---|---|---|
| ✅ | GET | /books/{bookId}/categories?type= | 👥 | 공통 + 가계부 카테고리 (`system` 플래그) |
| ✅ | POST / PATCH / DELETE | /books/{bookId}/categories[/{id}] | 🛡 | 사용자 정의 카테고리 관리 (시스템 항목은 404, 이름 중복 409 DUPLICATE_NAME) |
| ✅ | GET | /books/{bookId}/payment-methods | 👥 | 결제 수단 |
| ✅ | POST / PATCH / DELETE | /books/{bookId}/payment-methods[/{id}] | 🛡 | 결제 수단 관리 |

### 4.8 거래 (F03, F04)
| 상태 | 메서드 | 경로 | 권한 | 설명 |
|---|---|---|---|---|
| ✅ | GET | /books/{bookId}/transactions | 👥 | 목록(페이지). `from,to`(기본 이번 달, 최대 1년), `type,visibility,categoryIds,memberId(결제자),keyword,page,size(≤100)`. 정렬 날짜↓ |
| ✅ | POST | /books/{bookId}/transactions | 👥 | 등록 → 201. 공유 가계부는 `visibility` 생략 또는 BOOK 만 (PRIVATE → 400, D-34) |
| ✅ | GET | /books/{bookId}/transactions/{txId} | 👥 | 상세(PRIVATE는 작성자만, 그 외 404). `editable`, `locked`, `version` 포함 |
| ✅ | PUT | /books/{bookId}/transactions/{txId} | 👥 | 수정(작성자 또는 BOOK 거래의 ADMIN, D-08 / 정산 잠금 409 D-05 / `version` 불일치 409). 공개 범위는 작성자만 변경. 공유 가계부에서 BOOK → PRIVATE 변경은 400 (D-34), 이미 PRIVATE 인 거래는 그대로 수정 또는 BOOK 으로 변경 가능 |
| ✅ | DELETE | /books/{bookId}/transactions/{txId} | 👥 | 삭제(소프트) |
| ✅ | GET | /books/{bookId}/transactions/private-summary | 👥 | `{count}` 이 가계부에 남은 내 PRIVATE 거래 수 (정리 안내용, D-34) |
| ✅ | POST | /books/{bookId}/transactions/{txId}/move-to-personal | 👥(작성자) | 공유 가계부의 내 PRIVATE 거래 한 건을 개인 가계부로 옮김 → 개인 가계부의 새 거래. 남의 거래 404, 공개 거래 400, 개인 가계부 400 `PERSONAL_BOOK_RESTRICTED` (D-34) |
| ✅ | POST | /books/{bookId}/transactions/move-to-personal | 👥 | 이 가계부의 내 PRIVATE 거래를 모두 옮김 → `{personalBookId, moved, uncategorized}` (D-34) |
| ✅ | GET | /books/{bookId}/calendar?month=YYYY-MM | 👥 | 일자별 수입·지출 합계 + 월 합계 (요청자가 볼 수 있는 거래 기준). `privateIncome`·`privateExpense` = 그중 내 PRIVATE 거래 금액(공유 가계부만, 통계·대시보드에는 빠진다는 안내용, D-28) |
| ✅ | GET | /books/{bookId}/summary?from=&to= | 👥 | 기간 수입·지출 합계 |

거래 등록 요청 예시
```json
{
  "type": "EXPENSE",
  "visibility": "BOOK",
  "title": "저녁 식사",
  "amount": 45000,
  "transactionDate": "2026-11-08",
  "categoryId": 3,
  "paymentMethodId": 2,
  "payerId": 10,
  "shareType": "RATIO",
  "shares": [ { "userId": 10, "ratio": 60 }, { "userId": 11, "ratio": 40 } ],
  "memo": "생일 저녁"
}
```
- `EQUAL`: `shares[].userId`만 전달, 서버가 원 단위 분할(나머지는 결제자, D-11)
- `RATIO`: ratio 합 = 100, 서버가 금액 계산
- `AMOUNT`: amount 합 = 거래 금액
- PRIVATE·개인 가계부: `payerId`, `shares` 무시하고 작성자 본인으로 설정(D-02, D-03)

### 4.9 예산 (F05)
| 상태 | 메서드 | 경로 | 권한 | 설명 |
|---|---|---|---|---|
| ✅ | GET | /books/{bookId}/budgets?month= | 👥 | 예산 + 사용액·사용률·잔여·초과 여부 (공유 = 공유 지출만) |
| ✅ | PUT | /books/{bookId}/budgets | 🛡(개인=본인) | 월 예산 일괄 저장 `{month, total, categories[]}` — 빠진 카테고리 예산은 삭제 |
| ✅ | POST | /books/{bookId}/budgets/copy?from=&to= | 🛡 | 전월 예산 복사(Q-03), 대상 월에 예산 있으면 409 |
| ✅ | DELETE | /books/{bookId}/budgets/{budgetId} | 🛡 | 삭제 |

### 4.10 통계 (F06)
| 상태 | 메서드 | 경로 | 권한 | 설명 |
|---|---|---|---|---|
| ✅ | GET | /books/{bookId}/stats/monthly?month= | 👥 | 수입·지출·수지 + 전월 대비 증감액·증감률(전월 0 이면 null) |
| ✅ | GET | /books/{bookId}/stats/categories?month=&type= | 👥 | 카테고리별 합계·비율·건수 (미분류 포함) |
| ✅ | GET | /books/{bookId}/stats/members?month= | 👥 | 구성원별 결제액·부담액·차액(BOOK 거래만) |
| ✅ | GET | /books/{bookId}/stats/yearly?year= | 👥 | 연간 월별 추이 |

통계 범위: 공유 가계부 통계는 BOOK 거래만 집계(D-03). 본인 PRIVATE 거래 포함 여부는 `includeMyPrivate=true` 옵션(본인에게만 의미 있음).

### 4.11 대시보드 (F12)
| 상태 | 메서드 | 경로 | 권한 | 설명 |
|---|---|---|---|---|
| ✅ | GET | /dashboard?month= | 👤 | `personal{income,expense,net}`, `sharedBooks[{bookId,name,income,expense,net,myPaid,myBurden,myPrivateIncome,myPrivateExpense}]` (myPrivate* = 합계에서 빠진 내 PRIVATE 거래, 본인 안내용), `recentTransactions`, `topCategories` — **합산 잔액 필드 없음**(D-18) |

### 4.12 정산 (F07)
| 상태 | 메서드 | 경로 | 권한 | 설명 |
|---|---|---|---|---|
| ✅ | GET | /books/{bookId}/settlements/preview?from=&to= | 👥 | 저장 없이 미리 계산 (미정산 BOOK 지출 대상) |
| ✅ | POST | /books/{bookId}/settlements | 👥 | 정산 요청 `{from,to,previousSettlementId?}` → 대상 거래 잠금. 대상 없으면 400 NOTHING_TO_SETTLE |
| ✅ | GET | /books/{bookId}/settlements | 👥 | 정산 이력(페이지) |
| ✅ | GET | /books/{bookId}/settlements/{id} | 👥 | 상세(구성원 잔액, 송금 항목, 포함 거래 스냅샷, canManage) |
| ✅ | POST | /books/{bookId}/settlements/{id}/complete | 요청자·🛡 | 완료 처리 (REQUESTED 만, 아니면 409 INVALID_SETTLEMENT_STATUS) |
| ✅ | POST | /books/{bookId}/settlements/{id}/cancel | 요청자·🛡 | 취소 `{reason}` (REQUESTED·COMPLETED) → 거래 잠금 해제, 기록 보존 |

### 4.13 MVP 이후
반복 거래 `/books/{bookId}/recurring-transactions`, 알림 `/notifications`, 첨부 `/books/{bookId}/transactions/{txId}/attachments`, 내보내기 `/books/{bookId}/export?format=csv`

## 5. 화면 ↔ 라우트 ↔ API

| # | 화면 | 프론트 라우트 | 주요 API |
|---|---|---|---|
| 0 | 소개 랜딩 (정적) | `/landing/index.html` — 비로그인으로 `/` 접근 시 이동 (설치한 앱으로 열면 건너뛰고 `/login`, D-33) | 없음 |
| 1 | 로그인 | `/login` | POST /auth/login |
| 2 | 회원가입 | `/signup` (약관 동의 필수) | GET /auth/email-availability, POST /auth/signup |
| + | 비밀번호 재설정 요청 | `/forgot-password` | POST /auth/password-reset/request |
| + | 새 비밀번호 정하기 | `/reset-password#token=…` (로그인 여부 무관, 토큰은 `#` 뒤 — Referer·서버 로그에 남지 않음) | POST /auth/password-reset/confirm |
| + | 이용약관 · 개인정보처리방침 | `/terms`, `/privacy` (로그인 여부 무관) | 없음 |
| 3 | 통합 대시보드 | `/` (로그인 상태) | GET /dashboard |
| 4·5 | 개인/공유 가계부 홈 | `/books/:bookId` (월 달력 기본) | GET /books/{id}, /calendar, /summary |
| 6 | 가계부 선택·전환 | 사이드바/상단 스위처, `/books` | GET /books, POST /books |
| 7 | 월별 달력 | `/books/:bookId/calendar` | GET /calendar, /transactions?from=&to= |
| 8 | 거래 목록 | `/books/:bookId/transactions` | GET /transactions |
| 9 | 거래 등록·수정 | `/books/:bookId/transactions/new`, `/:txId/edit` | POST/PUT /transactions, GET /categories, /payment-methods, /members |
| 10 | 거래 상세 | `/books/:bookId/transactions/:txId` | GET /transactions/{id} |
| 11 | 통계 | `/books/:bookId/stats` | GET /stats/* |
| 12 | 예산 | `/books/:bookId/budgets` | GET/PUT /budgets |
| 13 | 정산 | `/books/:bookId/settlements`, `/:id` | /settlements/* |
| 14 | 구성원 관리 | `/books/:bookId/members` | /members, /invitations |
| 15 | 설정 | `/settings` | /users/me, /users/me/settings |
| + | 초대 수락 | `/invite/:code` | GET/POST /invitations/{code} |

내비게이션
- **모바일**: 하단 탭 — 홈 · 달력 · ＋(거래 등록, 중앙 강조) · 통계 · 더보기(예산/정산/구성원/설정). 상단에 가계부 스위처
- **PC(≥1024px)**: 좌측 사이드바 — 가계부 스위처(개인/공유 그룹 구분) → 메뉴 → 하단 사용자·설정
