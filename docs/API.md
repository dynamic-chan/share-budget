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
- 공개 API(인증 불필요): `POST /auth/signup`, `GET /auth/email-availability`, `POST /auth/login`, `POST /auth/refresh`, `POST /auth/logout`, `POST /auth/password-reset/*`, `POST /auth/email-verification/confirm`, 간편 로그인 `GET /auth/oauth/providers`·`/auth/oauth/{provider}/authorize`·`/callback`, `GET·POST /auth/oauth/signup`, `GET /system/ping`, Swagger, Actuator health
- 간편 로그인 흐름 쿠키(D-37): `sl_oauth_state`(state·PKCE, 10분), `sl_oauth_signup`(가입 티켓, 10분) — `HttpOnly; Secure; SameSite=Lax; Path=/api/v1/auth/oauth`, JWT_SECRET 에서 파생한 키로 서명. 제공자에서 돌아오는 이동은 다른 사이트에서 시작되므로 Lax
- Refresh Token 회전: 사용할 때마다 새 쿠키 발급. 회전된 토큰이 30초 안에 다시 오면 `REFRESH_TOKEN_ROTATED`(쿠키 유지, 프론트가 1회 재시도), 30초 이후면 탈취로 보고 같은 계열 전체 폐기 → `INVALID_REFRESH_TOKEN`
- 가계부 하위 API(`/books/{bookId}/**`)는 모두 **ACTIVE 구성원 검증** 후 처리. 비구성원 → `404 BOOK_NOT_FOUND`
- **이메일 인증 전(D-50)**: Access Token 의 `ev` 가 false 면 `GET /users/me`, `GET /users/me/settings`, `POST /auth/email-verification/resend`, `DELETE /users/me` (와 공개 API)만 쓸 수 있고 나머지는 `403 EMAIL_NOT_VERIFIED`. 인증 후 `POST /auth/refresh` 로 `ev=true` 토큰을 받는다. `ev` 가 없는 예전 토큰은 인증된 것으로 본다(최대 30분)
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
| 400 | EMAIL_VERIFICATION_TOKEN_INVALID | 이메일 인증 링크가 없음·만료(24시간)·이미 사용됨 (D-50) |
| 403 | EMAIL_NOT_VERIFIED | 이메일 인증 전 계정이 인증 화면 밖의 API 호출 (D-50) — 프론트는 재발급 후 한 번 재시도, 여전히 인증 전이면 인증 안내 화면 |
| 429 | EMAIL_VERIFICATION_TOO_SOON | 인증 메일 다시 보내기 60초 간격·시간당 5회 초과 (D-50). `Retry-After` 헤더 |
| 409 | ADMIN_TRANSFER_REQUIRED | 다른 구성원이 있는 공유 가계부의 유일 ADMIN 탈퇴 (D-13) |
| 400 | PASSWORD_NOT_SET | 비밀번호가 없는 소셜 전용 계정의 비밀번호 변경 → 만들기를 써야 함 |
| 409 | PASSWORD_ALREADY_SET | 이미 비밀번호가 있는데 만들기 요청 |
| 400 | PASSWORD_REQUIRES_EMAIL | 이메일이 없는 계정의 비밀번호 만들기 (D-38) |
| 404 | OAUTH_PROVIDER_DISABLED | 키가 설정되지 않았거나 모르는 제공자 |
| 400 | OAUTH_STATE_INVALID | 콜백 state 불일치·흐름 쿠키 없음·만료 (결과 화면 code) |
| 400 | OAUTH_CANCELLED | 제공자 동의 화면에서 취소 (결과 화면 code) |
| 502 | OAUTH_PROVIDER_ERROR | 제공자 토큰·회원 정보 조회 실패, PKCE 불일치 (결과 화면 code) |
| 409 | OAUTH_EMAIL_IN_USE | 제공자가 확인한 이메일이 다른 계정 것 — 자동으로 합치지 않음 (D-37) |
| 409 | OAUTH_ALREADY_LINKED | 이미 다른 계정에 연결된 소셜 계정, 같은 가입 티켓 재사용 |
| 409 | OAUTH_PROVIDER_ALREADY_LINKED | 같은 제공자의 다른 계정이 이미 연결됨 |
| 400 | OAUTH_SIGNUP_EXPIRED | 가입 티켓 없음·만료(10분) |
| 404 | SOCIAL_ACCOUNT_NOT_FOUND | 연결되지 않은 제공자 해제 |
| 409 | LAST_LOGIN_METHOD | 이메일·비밀번호 로그인을 쓸 수 없는 계정의 마지막 소셜 연결 해제 |
| 403 | FORBIDDEN | 권한 부족(예: MEMBER가 ADMIN 기능 호출) |
| 404 | NOT_FOUND / BOOK_NOT_FOUND / TRANSACTION_NOT_FOUND | 없음 **또는 접근 권한 없음** |
| 409 | DUPLICATE_EMAIL | 이메일 중복 |
| 409 | ALREADY_MEMBER | 이미 참여 중 |
| 409 | TRANSACTION_LOCKED_BY_SETTLEMENT | 정산 포함 거래 수정·삭제 |
| 409 | LAST_ADMIN | 마지막 ADMIN 나가기/강등 |
| 409 | CONCURRENT_MODIFICATION | 낙관적 락 충돌 |
| 429 | LOGIN_TEMPORARILY_LOCKED | 로그인 실패 반복으로 일시 잠금 (D-29). `Retry-After` 헤더(초), 메시지에 남은 시간 |
| 429 | TOO_MANY_REQUESTS | IP 별 인증 API 호출 한도 초과 (D-29, 재설정 요청·확인 포함 D-31, 이메일 인증 확인·다시 보내기 포함 D-50), 이메일 지정 초대 시간당 20회 초과, 명세서 읽기 대기 초과 (D-49). `Retry-After` 헤더 |
| 410 | INVITATION_EXPIRED | 초대 만료·회수·사용 횟수 소진·응답 완료·가계부 삭제 |
| 404 | INVITATION_NOT_FOUND | 없는 코드 또는 남에게 보낸 USER 초대 |
| 404 | INVITEE_NOT_FOUND | USER 초대 대상 이메일 미가입 또는 이메일 인증 전 (D-50) |
| 404 | MEMBER_NOT_FOUND | 해당 가계부의 활성 구성원이 아님 |
| 400 | PERSONAL_BOOK_RESTRICTED | 개인 가계부 초대·나가기·삭제 |
| 400 | CANNOT_TARGET_SELF | 자기 자신 제외 |
| 409 | ALREADY_INVITED | 대기 중인 USER 초대가 이미 있음 |
| 400 | IMPORT_FILE_EMPTY / IMPORT_FILE_TOO_LARGE | 가져오기 파일 없음 / 5MB 초과 (D-35) |
| 400 | IMPORT_FILE_UNSUPPORTED / IMPORT_FILE_UNREADABLE / IMPORT_FILE_ENCRYPTED | 엑셀·CSV 가 아님 / 손상 / 암호 걸린 파일 |
| 400 | IMPORT_FILE_TOO_MUCH_DATA | 엑셀 파일 전체 셀 30만 개·글자 400만 자 초과 (D-49) |
| 400 | IMPORT_INVALID_MAPPING | 직접 고른 열·시트·머리글 줄이 표 범위 밖이거나 날짜·내용·금액 열이 빠짐 |
| 400 | IMPORT_NO_ROWS / IMPORT_TOO_MANY_ROWS | 가져올 줄 없음(이미 모두 가져온 경우 포함) / 한 번에 500건 초과 |
| 404 | IMPORT_NOT_FOUND | 없는 묶음 **또는 남이 가져온 묶음** |
| 409 | IMPORT_ALREADY_REVERTED | 이미 되돌린 묶음 |
| 500 | INTERNAL_ERROR | 서버 오류(상세 미노출) |

## 4. 엔드포인트

### 4.1 시스템
| 상태 | 메서드 | 경로 | 권한 | 설명 |
|---|---|---|---|---|
| ✅ | GET | /system/ping | 🔓 | 연결 확인 (STEP 1) |

### 4.2 인증 (F01)
| 상태 | 메서드 | 경로 | 권한 | 설명 |
|---|---|---|---|---|
| ✅ | POST | /auth/signup | 🔓 | 회원가입 `{email, password, nickname, agreedToTerms, atLeast14}` + 개인 가계부·ADMIN 구성원·설정 자동 생성 → 201, 로그인 응답과 동일(바로 로그인). `agreedToTerms=true`(D-32)·`atLeast14=true`(D-51) 필수, 동의 버전·시각 저장. 인증 메일을 보내고 `user.emailVerified=false` — 인증 전에는 인증 화면 API 만 (D-50). 7일 안에 인증하지 않으면 계정 삭제, 2일 전 안내 메일 (D-53) |
| ✅ | GET | /auth/email-availability?email= | 🔓 | 이메일 중복 확인 (대소문자 무시) |
| ✅ | POST | /auth/login | 🔓 | 로그인 → `{accessToken, tokenType, expiresIn, user}` + Refresh 쿠키. 인증 전 계정이면 인증 메일을 보낸다(60초 간격·시간당 5회 안에서, D-50) |
| ✅ | POST | /auth/refresh | 🔓(cookie) | 토큰 재발급(회전) |
| ✅ | POST | /auth/logout | 🔓(cookie) | 현재 기기 Refresh Token 폐기, 쿠키 삭제 (Access 만료 상태에서도 가능) |
| ✅ | POST | /auth/password-reset/request | 🔓 | `{email}` 재설정 메일 요청 → **가입 여부와 관계없이 200**. 메일은 커밋 후 비동기 발송, 같은 계정 60초 간격·시간당 5회 (D-31) |
| ✅ | POST | /auth/password-reset/confirm | 🔓 | `{token, newPassword}` → 200 + Refresh 쿠키 삭제. 30분 1회용. 성공 시 남은 링크·모든 기기 로그인 폐기, 로그인 잠금 해제 (D-31). 메일함 주인이므로 이메일 인증도 마친 것으로 보고, 인증 전 계정이었다면 연결된 소셜 로그인을 끊는다 (D-50) |
| ✅ | POST | /auth/email-verification/confirm | 🔓 | `{token}` → 200. 24시간 1회용, 성공 시 남은 인증 링크 폐기. 로그인한 화면은 이어서 `/auth/refresh` 로 인증된 토큰을 받는다 (D-50) |
| ✅ | POST | /auth/email-verification/resend | 👤(인증 전 가능) | 인증 메일 다시 보내기 → 200. 60초 간격·시간당 5회 넘으면 429 `EMAIL_VERIFICATION_TOO_SOON`. 이미 인증했으면 아무것도 하지 않고 200 (D-50) |
| ✅ | GET | /auth/oauth/providers | 🔓 | 키가 설정된 간편 로그인 제공자 `[{provider: kakao\|google, label}]` (D-37) |
| ✅ | GET | /auth/oauth/{provider}/authorize?next=&account= | 🔓 | **페이지 이동용**. state·PKCE 흐름 쿠키를 심고 제공자 동의 화면으로 302. `next` 는 앱 안 상대 경로만(아니면 `/`). 구글은 이 기기에서 로그인했던 계정 쿠키(`sl_oauth_hint_google`)가 있으면 `login_hint` 로 그 계정에 바로, `account=choose` 면 계정 선택 화면 |
| ✅ | GET | /auth/oauth/{provider}/callback?code&state&error | 🔓(cookie) | 제공자가 호출. state·PKCE 확인 → `/oauth/result?status=success\|signup\|linked\|error&provider&code&next` 로 302. success = Refresh 쿠키, signup = 가입 티켓 쿠키. 토큰은 주소에 싣지 않음. 구글 로그인·연결 성공 시 계정 기억 쿠키(HttpOnly, 회원번호, 180일, Path `/api/v1/auth/oauth`) |
| ✅ | GET | /auth/oauth/signup | 🔓(cookie) | 가입 화면 정보 `{provider, label, email, nickname, next}` (회원번호는 내려보내지 않음) |
| ✅ | POST | /auth/oauth/signup | 🔓(cookie) | `{nickname, agreedToTerms, atLeast14}` → 201, 로그인 응답과 동일. 개인 가계부 자동 생성, 약관 동의 저장. 티켓 재사용 409. 구글이면 계정 기억 쿠키 |

### 4.3 사용자 (F01)
| 상태 | 메서드 | 경로 | 권한 | 설명 |
|---|---|---|---|---|
| ✅ | GET | /users/me | 👤(인증 전 가능) | 내 정보(+개인 가계부 id, `hasPassword`, `emailVerified` — D-50, `emailVerificationDeadline` — 이 시각까지 인증하지 않으면 계정 삭제, 인증했거나 기한 없는 계정은 null, D-53). 이메일 없는 소셜 가입자는 `email: null` (D-38). `lastUsedBookId` = 마지막으로 거래를 기록한 가계부(활성 구성원인 가계부만, 없으면 null) — 로그인·회원가입·재발급 응답의 `user` 에도 포함 (D-43) |
| ✅ | PATCH | /users/me | 👤 | 프로필(닉네임) 수정 |
| ✅ | PATCH | /users/me/password | 👤 | 비밀번호 변경(현재 비밀번호 확인, 전체 Refresh Token 폐기, 현재 기기에 새 세션 발급) |
| ✅ | POST | /users/me/password | 👤 | 비밀번호 만들기 `{newPassword}` — 소셜 전용 계정만(있으면 409, 이메일 없으면 400). 현재 기기에 새 세션 |
| ✅ | DELETE | /users/me | 👤(인증 전 가능) | 회원 탈퇴 `{password}` (D-13). 비밀번호 없는 소셜 전용 계정은 `{}`. 소셜 연결 삭제 + 카카오 앱 연결 끊기(커밋 후 비동기, D-37) |
| ✅ | GET | /users/me/social-accounts | 👤 | 로그인 수단 `{hasPassword, email, providers:[{provider, label, enabled, linked, email, linkedAt}]}` |
| ✅ | POST | /users/me/social-accounts/{provider}/link | 👤 | 연결 시작 `{next?}` → `{authorizationUrl}` + 흐름 쿠키. 프론트가 그 주소로 이동, 끝나면 `/oauth/result?status=linked`. 구글은 항상 계정 선택 화면 |
| ✅ | DELETE | /users/me/social-accounts/{provider} | 👤 | 연결 해제. 마지막 로그인 수단이면 409 `LAST_LOGIN_METHOD` |
| ✅ | GET / PATCH | /users/me/settings | 👤 | 사용자 설정 (기본 가계부 변경은 STEP 4). GET 은 인증 전에도 가능(테마, D-50) |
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
| ✅ | POST | /books/{bookId}/invitations | 🛡 | 초대 생성 `{type: CODE\|USER, email?, maxUses?(1~100), expiresInDays?(1~30, 기본 7)}` → code (링크는 프론트가 `/invite/{code}` 로 구성). USER 초대는 한 사람당 시간당 20회(실패 포함, 넘으면 429 — D-49) |
| ✅ | GET | /books/{bookId}/invitations | 🛡 | 사용 가능한 초대 목록 (PENDING·미만료) |
| ✅ | DELETE | /books/{bookId}/invitations/{invitationId} | 🛡 | 초대 회수 |
| ✅ | GET | /invitations/{code} | 👤 | 초대 미리보기(가계부명, 초대자, 구성원 수, alreadyMember). 코드는 대소문자·하이픈·공백 무시 |
| ✅ | POST | /invitations/{code}/accept | 👤 | 수락 → MEMBER 로 등록(예전 구성원은 같은 행 재활성화), 가계부 정보 반환 |
| ✅ | POST | /invitations/{code}/decline | 👤 | 거절(USER 초대만, CODE 는 400) |

### 4.7 카테고리·결제 수단 (F10)
| 상태 | 메서드 | 경로 | 권한 | 설명 |
|---|---|---|---|---|
| ✅ | GET | /books/{bookId}/categories?type= | 👥 | 공통 + 가계부 카테고리 `{id, type, name, icon, color, sortOrder, system, parentId, hidden}`. 숨긴 기본 카테고리도 내려 준다(`hidden=true`, 세부 항목은 상위 기준) — 고르기 목록에서 빼는 건 화면 몫 (D-40) |
| ✅ | GET | /books/{bookId}/categories/usage | 👥 | 카테고리별 거래 수 `[{categoryId, count}]` — **요청자가 볼 수 있는 거래만** 센다(남의 나만 보기 비노출). "안 쓴 기본 카테고리 정리" 후보 계산용 (D-40) |
| ✅ | POST / PATCH / DELETE | /books/{bookId}/categories[/{id}] | 🛡 | 사용자 정의 카테고리 관리 (시스템 항목은 404, 이름 중복 409 DUPLICATE_NAME). POST 에 `parentId` 를 주면 세부 항목 — 상위는 이 가계부에서 쓸 수 있는 최상위·같은 유형만(아니면 400 INVALID_CATEGORY, 다른 가계부 카테고리는 404). 이름 중복은 같은 상위 안에서만. 세부 항목은 색·아이콘 없이 상위를 따른다. 최상위를 지우면 세부 항목도 함께 삭제 |
| ✅ | POST | /books/{bookId}/categories/hidden | 🛡 | 기본 카테고리 숨기기 `{categoryIds[] ≤100}` (이미 숨긴 건 그대로). 사용자 정의 카테고리는 400 INVALID_CATEGORY (D-40) |
| ✅ | DELETE | /books/{bookId}/categories/hidden/{categoryId} | 🛡 | 숨긴 기본 카테고리 다시 보이기 |
| ✅ | GET | /books/{bookId}/payment-methods | 👥 | 결제 수단 |
| ✅ | POST / PATCH / DELETE | /books/{bookId}/payment-methods[/{id}] | 🛡 | 결제 수단 관리 |

### 4.8 거래 (F03, F04)
| 상태 | 메서드 | 경로 | 권한 | 설명 |
|---|---|---|---|---|
| ✅ | GET | /books/{bookId}/transactions | 👥 | 목록(페이지). `from,to`(기본 이번 달, 최대 1년), `type,visibility,categoryIds,memberId(결제자),keyword,page,size(≤100)`. 정렬 날짜↓. `categoryIds` 에 상위 카테고리를 주면 세부 항목 거래도 포함. 응답 `category` = `{id, name, icon, color, parentId, parentName}`(세부 항목 색은 상위 색) |
| ✅ | POST | /books/{bookId}/transactions | 👥 | 등록 → 201 |
| ✅ | GET | /books/{bookId}/transactions/{txId} | 👥 | 상세(PRIVATE는 작성자만, 그 외 404). `editable`, `locked`, `imported`(가져온 거래, V2.0), `version` 포함. 목록 항목에도 `imported` |
| ✅ | PUT | /books/{bookId}/transactions/{txId} | 👥 | 수정(작성자 또는 BOOK 거래의 ADMIN, D-08 / 정산 잠금 409 D-05 / `version` 불일치 409). 공개 범위는 작성자만 변경 |
| ✅ | DELETE | /books/{bookId}/transactions/{txId} | 👥 | 삭제(소프트) |
| ✅ | PATCH | /books/{bookId}/transactions/visibility | 👥 | 공개 범위 일괄 변경 (D-46, 공유 가계부만 — 개인 400 `PERSONAL_BOOK_RESTRICTED`). 본문 `{transactionIds(1~100), visibility}` → `{changed, unchanged}`. 내가 쓴 미정산 거래만, 하나라도 안 되면 전부 취소(남의 PRIVATE·없는 거래 404, 남의 거래 403, 정산 잠금 409). 함께 보기 지출 = 결제자 나·구성원 전원 1/N, 나만 보기 = 결제자·부담자 나 |
| ✅ | GET | /books/{bookId}/calendar?month=YYYY-MM&includeMyPrivate= | 👥 | 일자별 수입·지출 합계 + 월 합계. `includeMyPrivate`(기본 true) = 요청자가 볼 수 있는 거래 전부, `false` = 공유 가계부에서 BOOK 거래만(달력의 ‘내 나만 보기 포함’ 스위치, D-42 — 개인 가계부는 무관). 남의 PRIVATE 는 어느 쪽이든 없음. `privateIncome`·`privateExpense` = 이 달 내 PRIVATE 거래 금액(공유 가계부만, 합계에 들어갔는지·빠졌는지 안내용) |
| ✅ | GET | /books/{bookId}/summary?from=&to= | 👥 | 기간 수입·지출 합계 |
| ✅ | GET | /books/{bookId}/transactions/totals | 👥 | 목록과 같은 조건(`page,size` 제외)의 `count`·`income`·`expense`. 요청자가 볼 수 있는 거래만(남의 PRIVATE 제외). 거래 목록에 필터를 걸었을 때 위 합계로 사용 (D-42) |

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

### 4.8-1 명세서 가져오기 (V2.0, D-35·D-36)
| 상태 | 메서드 | 경로 | 권한 | 설명 |
|---|---|---|---|---|
| ✅ | POST | /books/{bookId}/imports/preview | 👥 | **multipart** `file`(xlsx·xls·CSV·TSV·HTML 로 저장된 xls, 5MB) + 선택 쿼리 `sheet, headerRow, date, title, amount, withdrawal, deposit`(열 번호 0부터, `headerRow=-1` 머리글 없음). 저장 없이 읽기만 → `{fileName, sheets[], sheet, autoDetected, mapping\|null, headerRow, columns[{index,label}], samples[][], rows[]}`. 열을 못 알아보면 `mapping=null`·`rows=[]` → 화면에서 열 지정. `headerRow` 만 보내면 그 줄 기준 열 이름·예시만 다시 보여 줌. 행 `status`: `READY`(기본 선택) / `DUPLICATE`(보이는 거래와 날짜·금액·유형·내용 같음, 기본 제외) / `CANCELLED`(취소·환불·음수, 기본 제외) / `IMPORTED`(내가 이미 가져옴, 선택 불가) / `INVALID`(읽지 못함, `message`). `suggestedCategoryId` = 전에 같은 가맹점에 고른 카테고리. 사용자별 10분 30회 |
| ✅ | POST | /books/{bookId}/imports/text-preview | 👥 | 결제 문자 읽기 `{text}`(필수, 20,000자 이하, D-54) → 저장 없이 미리보기, 응답은 `/preview` 와 같은 모양(`fileName=null`, `mapping=null`, `rows[].rowNumber` = 몇 번째 문자). 금액·날짜가 있는 문자가 하나도 없으면 400 IMPORT_NO_ROWS. 원문은 저장·기록하지 않는다. 사용자별 10분 30회(파일 미리보기와 합산) |
| ✅ | POST | /books/{bookId}/imports | 👥 | 등록 `{source?, fileName, paymentMethodId?, rows[{rowNumber, transactionDate, title, amount, type, occurrence, visibility, categoryId?}] ≤500}` → 201 `{batchId, created, skipped}`. `source` = `FILE`(기본) / `TEXT`(결제 문자, `fileName` 무시). 결제자 = 나, 공유 가계부 BOOK 지출은 활성 구성원 균등 분할, 개인 가계부는 PRIVATE 강제. 이미 가져온 줄은 건너뜀(모두 건너뛰면 400 IMPORT_NO_ROWS). 줄 오류는 "N번째 줄: …" 메시지로 전체 취소. 사용자별 10분 20회 |
| ✅ | GET | /books/{bookId}/imports | 👥 | **내가** 가져온 최근 20개 `[{id, source, fileName, rowCount, remaining, locked, createdAt, revertedAt}]` |
| ✅ | DELETE | /books/{bookId}/imports/{batchId} | 가져온 본인 | 되돌리기 → `{deleted, keptLocked}`. 정산에 포함된 거래는 남김. 남의 묶음 404, 이미 되돌림 409 |

- 원본 파일은 디스크·DB 에 남기지 않는다(메모리에서 읽고 버림). 8자리 이상 숫자(카드·계좌 번호)는 `****1234` 로 가려 저장
- 중복 비교는 요청자가 볼 수 있는 거래만 대상 — 다른 구성원의 나만 보기 거래는 비교에도 쓰지 않는다(핵심 정책 4)
- nginx 는 이 미리보기 경로만 본문 6MB 허용(`deploy/nginx.conf`), 나머지 `/api/` 는 1MB

### 4.9 예산 (F05)
| 상태 | 메서드 | 경로 | 권한 | 설명 |
|---|---|---|---|---|
| ✅ | GET | /books/{bookId}/budgets?month= | 👥 | 예산 + 사용액·사용률·잔여·초과 여부 (공유 = 공유 지출만). 최상위 카테고리 예산은 세부 항목 지출 포함하고 `breakdown[]` 에 세부 항목별 사용액(상위로만 기록한 금액은 "세부 미지정"), 세부 항목 예산은 그 항목만(`parentId`). 이름은 "상위 › 세부". `members[]` = 구성원별 예산(사용액 = 그 구성원 부담액). 그 달에 정한 예산이 없으면 이전에 정한 달 예산을 이어받는다 — `sourceMonth`(적용 중인 예산을 정한 달, 없으면 null)·`inherited` (D-41) |
| ✅ | PUT | /books/{bookId}/budgets | 🛡(개인=본인) | 월 예산 일괄 저장 `{month, total, categories[], members[{userId, amount}]}` — 빠진 예산은 삭제, 이 달부터 다음에 정한 달 전까지 이어진다. 모두 비우면 "이 달부터 예산 없음". `members` 는 공유 가계부의 현재 구성원만(개인 가계부 400 PERSONAL_BOOK_RESTRICTED, 구성원 아님 400 INVALID_REQUEST). D-45: 상위 카테고리 예산 ≥ 세부 예산 합계, `total` ≥ 최상위 카테고리 예산 합계(넘으면 400 INVALID_REQUEST). 세부 예산이 있는데 상위를 비우면 세부 합계로, 카테고리 예산이 있는데 `total` 을 비우면 최상위 합계로 저장 |
| ✅ | DELETE | /books/{bookId}/budgets?month= | 🛡 | 이 달에 직접 정한 예산을 지우고 이전 예산을 다시 이어받는다 (D-41) |
| ✅ | POST | /books/{bookId}/budgets/copy?from=&to= | 🛡 | 전월 예산 복사(Q-03, from 달에 적용 중인 예산), 대상 월을 이미 직접 정했으면 409. D-41 이후 화면에서는 쓰지 않는다(예산이 자동으로 이어짐) |
| ✅ | DELETE | /books/{bookId}/budgets/{budgetId} | 🛡 | 삭제 |

### 4.10 통계 (F06)
| 상태 | 메서드 | 경로 | 권한 | 설명 |
|---|---|---|---|---|
| ✅ | GET | /books/{bookId}/stats/monthly?month=&includeMyPrivate= | 👥 | 수입·지출·수지 + 전월 대비 증감액·증감률(전월 0 이면 null) |
| ✅ | GET | /books/{bookId}/stats/categories?month=&type=&includeMyPrivate= | 👥 | 최상위 카테고리별 합계·비율·건수 (미분류 포함). 세부 항목 금액은 상위에 합산하고 `children[]` 로 세부 내역을 준다(비율은 상위 금액 대비, 상위로만 기록한 금액은 "세부 미지정") (D-40) |
| ✅ | GET | /books/{bookId}/stats/members?month= | 👥 | 구성원별 결제액·부담액·차액(BOOK 거래만, `includeMyPrivate` 없음) |
| ✅ | GET | /books/{bookId}/stats/yearly?year=&includeMyPrivate= | 👥 | 연간 월별 추이 |

통계 범위: 공유 가계부 통계는 BOOK 거래만 집계(D-03). `includeMyPrivate=true`(기본 false)면 월 요약·카테고리·연간에 **요청자 본인의** PRIVATE 거래를 더한다(D-42). 다른 구성원의 PRIVATE 는 어떤 경우에도 넣지 않는다. 구성원별·예산·정산은 옵션 없이 BOOK 만.

### 4.11 대시보드 (F12)
| 상태 | 메서드 | 경로 | 권한 | 설명 |
|---|---|---|---|---|
| ✅ | GET | /dashboard?month=&bookType= | 👤 | `bookType`(PERSONAL/SHARED, 선택) = 최근 거래를 그 유형의 가계부로만(D-44). `personal{income,expense,net}`, `sharedBooks[{bookId,name,income,expense,net,myPaid,myBurden,myPrivateIncome,myPrivateExpense}]` (myPrivate* = 합계에서 빠진 내 PRIVATE 거래, 본인 안내용), `recentTransactions`, `topCategories` — **합산 잔액 필드 없음**(D-18) |

### 4.12 정산 (F07)
| 상태 | 메서드 | 경로 | 권한 | 설명 |
|---|---|---|---|---|
| ✅ | GET | /books/{bookId}/settlements/preview?from=&to= | 👥 | 저장 없이 미리 계산 (미정산 BOOK 지출 대상) |
| ✅ | POST | /books/{bookId}/settlements | 👥 | 정산 요청 `{from,to,previousSettlementId?}` → 대상 거래 잠금. 대상 없으면 400 NOTHING_TO_SETTLE |
| ✅ | GET | /books/{bookId}/settlements | 👥 | 정산 이력(페이지) |
| ✅ | GET | /books/{bookId}/settlements/{id} | 👥 | 상세(구성원 잔액, 송금 항목, 포함 거래 스냅샷, canManage). 지금 볼 수 없게 된 거래(취소 뒤 나만 보기·삭제)는 `hidden: true`, 제목·카테고리 null (D-48) |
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
| + | 이메일 인증 링크 | `/verify-email#token=…` (로그인 여부 무관, 열자마자 인증 후 재발급) | POST /auth/email-verification/confirm, POST /auth/refresh |
| + | 이메일 인증 안내 | 로그인이 필요한 모든 주소 — 인증 전이면 원래 화면 대신 표시, 인증하면 같은 주소에서 원래 화면 (D-50) | GET /users/me, POST /auth/email-verification/resend |
| + | 이용약관 · 개인정보처리방침 | `/terms`, `/privacy` (로그인 여부 무관) | 없음 |
| + | 간편 로그인 버튼 | `/login`, `/signup` 아래 (키가 설정된 제공자만). 로그인 화면은 이 기기에서 마지막으로 쓴 방법(이메일·카카오·구글)에 "최근 사용" 표시(브라우저 저장소 `shared-ledger:last-login`), 마지막이 구글이면 "다른 구글 계정으로 로그인"(`account=choose`) | GET /auth/oauth/providers → 페이지 이동 /auth/oauth/{provider}/authorize |
| + | 간편 로그인 결과 | `/oauth/result?status=…` (로그인 여부 무관) — 성공은 `next`, 처음이면 가입, 오류는 안내 | 없음 (세션은 앱 시작 시 Refresh 쿠키로 복구) |
| + | 간편 가입 | `/oauth/signup?redirect=` (닉네임 + 약관 동의 + 만 14세 확인) | GET/POST /auth/oauth/signup |
| 3 | 통합 대시보드 | `/` (로그인 상태). 지금 열려 있는 가계부(로그인 직후엔 `lastUsedBookId`, D-43)의 유형 영역만 보여 준다 — 개인이면 개인 영역, 공유면 공유 가계부 영역(지금 카드 먼저). 최근 거래도 같은 유형만(`bookType`), 영역 아래 링크로 다른 유형으로 전환(D-44). 공유 가계부 영역의 "내 나만 보기 포함" 스위치를 켜면 카드 합계에 `myPrivateIncome`·`myPrivateExpense` 를 더해 보여 준다(내 결제·내 부담은 그대로, D-42) | GET /dashboard |
| 4·5 | 개인/공유 가계부 홈 | `/books/:bookId` (월 달력 기본) | GET /books/{id}, /calendar, /summary |
| 6 | 가계부 선택·전환 | 사이드바/상단 스위처, `/books` | GET /books, POST /books |
| 7 | 월별 달력 | `/books/:bookId/calendar` | GET /calendar, /transactions?from=&to= |
| 8 | 거래 목록 | `/books/:bookId/transactions` (가져온 거래 아이콘, 머리에 "가져오기" 버튼). 필터를 걸면 위 합계를 "조건에 맞는 거래 N건·수입·지출"로. 공유 가계부는 "여러 건 고르기"로 내 거래의 공개 범위를 한꺼번에 변경(D-46) | GET /transactions, /transactions/totals, PATCH /transactions/visibility |
| + | 내역 가져오기 | `/books/:bookId/import` — "명세서 파일 / 결제 문자" 탭. 파일 고르기 → (열 지정) → 미리보기(줄 선택·카테고리·공개 범위·결제수단) → 등록, 내가 가져온 기록·되돌리기 | /imports/preview, /imports/text-preview, POST/GET/DELETE /imports |
| + | 결제 문자 공유받기 | `/share?text=` — 안드로이드 설치 앱의 공유 대상(D-54). 문자를 메모리에 맡기고 주소에서 먼저 치운 뒤, 비로그인이면 `/login?redirect=/share`(문자는 주소에 싣지 않음), 로그인 상태면 마지막 기록 가계부(없으면 개인 가계부)의 가져오기 화면으로 넘김 | — |
| 9 | 거래 등록·수정 | `/books/:bookId/transactions/new`, `/:txId/edit` — 지출이면 고른 카테고리·이번 달 전체·내 예산의 남은 금액과 이 거래 후 금액 안내(넘어도 저장 가능, 수정 중인 거래는 빼고 계산, 공유 가계부의 나만 보기 거래는 예산에 안 들어간다고 안내, D-41) | POST/PUT /transactions, GET /categories, /payment-methods, /members, /budgets |
| 10 | 거래 상세 | `/books/:bookId/transactions/:txId` | GET /transactions/{id} |
| 11 | 통계 | `/books/:bookId/stats` — 카테고리(세부 항목)를 누르면 그 달·그 카테고리 거래 목록으로(공유 가계부는 스위치가 꺼져 있으면 함께 보기 거래만). 공유 가계부는 "내 나만 보기 포함" 스위치(이 기기에 기억, 홈 공유 카드와 같은 설정, D-42) | GET /stats/* |
| 12 | 예산 | `/books/:bookId/budgets` — 이어받는 예산 안내, 월 전체·구성원별(공유)·카테고리 예산, 상위 예산 아래 세부 항목별 사용액(누르면 그 달 거래 목록), 세부 예산·카테고리 예산 합계와 미지정 몫 안내, 입력 중 합계 초과면 저장 버튼 잠금(D-45), "이번 달부터 예산 없음"·"이 달 설정 지우기"(관리자) | GET/PUT/DELETE /budgets |
| 13 | 정산 | `/books/:bookId/settlements`, `/:id` | /settlements/* |
| 14 | 구성원 관리 | `/books/:bookId/members` | /members, /invitations |
| + | 카테고리 관리 | `/books/:bookId/categories` — 지출/수입 탭, 추가(색)·세부 추가·수정·삭제, 기본 카테고리 숨기기·다시 보이기, "안 쓴 기본 카테고리 정리". 관리자(개인 가계부는 본인)만 변경, 구성원은 보기만 (D-40) | /categories, /categories/usage, /categories/hidden |
| 15 | 설정 | `/settings` (로그인 수단: 연결·해제, 소셜 전용 계정은 비밀번호 만들기) | /users/me, /users/me/settings, /users/me/social-accounts |
| + | 초대 수락 | `/invite/:code` | GET/POST /invitations/{code} |

내비게이션
- **모바일**: 하단 탭 — 홈 · 달력 · ＋(거래 등록, 중앙 강조) · 통계 · 더보기(거래 내역/명세서 가져오기/예산/정산/구성원/카테고리/설정). 상단에 가계부 스위처
- **PC(≥1024px)**: 좌측 사이드바 — 가계부 스위처(개인/공유 그룹 구분) → 메뉴(홈/달력/거래 내역/명세서 가져오기/통계/예산/정산/구성원/카테고리) → 하단 사용자·설정
