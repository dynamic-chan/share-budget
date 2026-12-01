# DEVELOPMENT — 아키텍처 · 개발 환경 · 구현 계획

## 1. 전체 아키텍처

```
┌──────────────────────────┐   HTTPS / JSON    ┌───────────────────────────────┐   JDBC (TLS)   ┌──────────────────────────┐
│ Frontend (SPA)           │ ────────────────▶ │ Backend (Spring Boot 3.5)     │ ─────────────▶ │ Supabase PostgreSQL 17   │
│ React 19 · Vite 7 · TS   │  Bearer Access    │ Security(JWT) · Web · JPA     │  Session Pooler│ schema: ledger           │
│ React Router 7           │  + Refresh cookie │ Flyway · Validation · OpenAPI │  :5432         │ (Data API 미사용)         │
│ TanStack Query · Zustand │ ◀──────────────── │                               │                │                          │
│ Axios · Tailwind 4       │  ApiResponse<T>   │                               │                │                          │
└──────────────────────────┘                   └───────────────────────────────┘                └──────────────────────────┘
   개발: Vite dev server(5173) 가 /api → 8080 프록시 (CORS 불필요)
   운영: 정적 파일(CDN/Nginx) + API 서버 분리, 또는 같은 도메인 리버스 프록시
```

### 1.1 Backend 계층·패키지 구조 (도메인 우선)

```
com.sharedledger
├── SharedLedgerApplication
├── global/
│   ├── config/        Security, JPA Auditing, OpenAPI, CORS, Properties
│   ├── security/      JwtProvider, JwtAuthenticationFilter, CurrentUser, EntryPoint/AccessDeniedHandler   (STEP 3)
│   ├── response/      ApiResponse, PageResponse
│   ├── error/         ErrorCode, BusinessException, GlobalExceptionHandler, ErrorResponse
│   ├── entity/        BaseTimeEntity, SoftDeletableEntity
│   └── util/          MoneyUtils(분할·반올림)
└── domain/
    ├── system/        PingController
    ├── auth/          AuthController, AuthService, RefreshToken*                                         (STEP 3)
    ├── user/          UserController, UserService, User, UserRepository, dto/                           (STEP 3)
    ├── book/          Book, BookMember, BookAccessService(구성원·권한 검증 단일 진입점)                       (STEP 4)
    ├── invitation/                                                                                       (STEP 4)
    ├── category/  paymentmethod/                                                                         (STEP 5)
    ├── transaction/   Transaction, TransactionShare, ShareCalculator                                     (STEP 5)
    ├── statistics/  dashboard/                                                                           (STEP 6)
    ├── budget/  settlement/   SettlementCalculator(순수 로직, 단위 테스트 대상)                              (STEP 7)
    └── audit/
```

각 도메인: `controller → service → repository`, `entity`, `dto/{request,response}`.

규칙
- Controller: 요청 검증(`@Valid`)·인증 주체 추출·응답 변환만. 비즈니스 로직 금지
- Service: 트랜잭션 경계(`@Transactional`), 권한 검증, 비즈니스 규칙
- 권한 검증은 `BookAccessService.requireMember(bookId, userId)` / `requireAdmin(...)` 단일 진입점 사용
- Entity를 API 응답으로 반환 금지 → Response DTO(record) 변환
- 계산 로직(부담액 분할, 정산 상계)은 Spring 비의존 클래스로 분리하여 단위 테스트

### 1.2 Frontend 구조

```
frontend/src
├── main.tsx              진입점
├── app/                  App(Providers), router, queryClient
├── api/                  axios client(인터셉터: 토큰 첨부·401 시 refresh 재시도), 도메인별 API 함수, 타입
├── stores/               Zustand — authStore(accessToken, user), uiStore(현재 가계부)
├── components/
│   ├── layout/           AppLayout, Sidebar(PC), BottomNav(모바일), BookSwitcher
│   └── ui/               Button, Card, Amount, StateViews(Loading/Empty/Error) …
├── features/             도메인별 화면 컴포넌트·훅 (auth, books, transactions, stats, budgets, settlements)
├── pages/                라우트 단위 페이지
├── lib/                  format(통화·날짜), cn 등 유틸
└── styles/index.css      Tailwind 4 + 디자인 토큰(@theme)
```

- 서버 상태는 TanStack Query, 클라이언트 상태(토큰·현재 가계부·UI)는 Zustand
- 금액 표시는 `Intl.NumberFormat('ko-KR')` + `tabular-nums`, 수입/지출 색과 부호를 함께 사용(색각 이상 대응)

### 1.3 디자인 시스템 (D-25 디자인 재설정, 2026-11-10)

팔레트·폰트는 taste-skill(`design-taste-frontend`)의 `start.mjs deal --page software --trade fintech` 결과에서 골랐다. 토큰 원본: `frontend/src/styles/index.css`.

| 토큰 | 라이트 (white-mint-tiles) | 다크 (charcoal-room-sage) | 용도 |
|---|---|---|---|
| `canvas` / `surface` / `line` | #f3f3f3 / #ffffff / #e3e3e3 | #1c1c1c / #262626 / #3a3a3a | 배경·카드·구분선 |
| `ink` / `ink-muted` / `ink-subtle` | #232323 / #5a5d62 / #74777c | #f1f1ef / #c2c2bc / #9c9c96 | 글자 |
| `accent` + `on-accent` | #a1ffcb + #0d2b1c | #8fa68e + #111611 | **채움**(주 버튼·FAB·선택 칩) 과 그 위 글자 |
| `accent-strong` | #127349 | #b3c8b2 | **글자·테두리·포커스** (배경 대비 4.5:1 이상) |
| `accent-soft` | #e6fbef | #2d362c | 선택·강조 배경 |
| `income` / `expense` | #1d5fd6 / #d23744 | #82abff / #ff8b8b | 수입·지출 — 항상 +/− 부호와 함께 |
| `personal` / `shared` | #b45309 / #127349 | #f2a65a / #b3c8b2 | 대시보드 개인·공유 영역 |

규칙
- 포인트 색은 **역할로** 쓴다: 채움은 `bg-accent text-on-accent`, 글자·링크는 `text-accent-strong`, 선택 배경은 `bg-accent-soft` (밝은 민트를 글자색으로 쓰지 않는다)
- 보라 계열 금지 (taste-skill 규칙). 카테고리 색은 `lib/categoryColor.ts` 가 이름으로 고정 배정 (빨강·보라 제외 중간 톤)
- 폰트: 한글 Pretendard, 금액·숫자 Manrope(`font-num`, `<Amount>` 에 적용) + `tabular-nums`
- 반응: 버튼은 hover 배경 변경 + active 시 0.98 축소(`buttonClass`), 링크 카드는 `lift` 유틸(hover 2px 상승). `prefers-reduced-motion` 이면 움직임 제거
- 테마: `<html data-theme="light|dark">`, 없으면 시스템 설정. 원본은 서버 `user_settings.theme`, 깜빡임 방지용으로 `localStorage` 에도 저장(`lib/theme.ts`, 첫 화면 전에 읽는 `public/theme-init.js`). 설정 > 화면 테마에서 변경
- 차트는 텍스트 값 + 보조 막대(`BarList`). 색에만 의존하지 않는다
- 입력칸(input·select·textarea) 글자는 **휴대폰 폭에서 16px 이상** (`text-base sm:text-sm` 등). 16px 보다 작으면 휴대폰 브라우저가 입력칸을 누를 때 화면을 확대한다 (2026-11-13). 화면 확대 자체를 막는 `maximum-scale` 은 접근성 때문에 쓰지 않는다
- 금액은 줄임 표기(1.3만) 대신 숫자 그대로. 좁은 칸(달력 칸, 달력 위 합계)은 `lib/fitText.ts` 의 `fitFontVar()` 로 칸 너비(`@container`, `100cqi`)에 맞게 글자를 줄여 잘리지 않게 한다 — `<Amount fit>` 또는 달력의 `DayAmount`. 상한은 부모 글자 크기(달력 칸: 휴대폰 11px, 그 이상 13px)
- **작은 화면(320~375px)** (2026-11-23): 한글은 띄어쓰기 단위로 줄바꿈(`body` 의 `word-break: keep-all` + `overflow-wrap: break-word`). 버튼 글자·금액은 줄바꿈 안 함(`buttonClass`·`<Amount>` 의 `whitespace-nowrap`) — 대신 `PageHeader`·`Card` 머리글은 `flex-wrap` 으로 버튼을 다음 줄로 보낸다. 칸이 나뉘는 금액(홈 합계 3칸, 구성원 표 `MemberMoneyTable`)은 `fit`. 페이지 그리드는 `grid-cols-1`(내용 폭으로 칸이 늘어나지 않게). `cn()` 은 클래스 충돌을 풀지 않으므로 화면별로 숨길 때 `hidden lg:inline-flex` 대신 `max-lg:hidden`
- **보안 헤더(CSP, D-49)**: 운영 nginx 가 `script-src 'self'` 로 **인라인 스크립트를 막는다** — `index.html`·랜딩에 `<script>…</script>` 를 넣지 말고 파일로(`public/theme-init.js`, `public/landing/boot.js`). 새 외부 글꼴·이미지·API 주소를 쓰면 `deploy/nginx.conf` 의 `Content-Security-Policy` 에 추가하고 서버에도 반영
- 수입 − 지출은 화면에서 **"합계"** 로 부른다 (2026-11-12, 기존 "수지")
- 공유 가계부의 내 ‘나만 보기’ 거래: 달력은 포함, 홈 공유 카드·통계는 제외(D-27·D-28). 두 숫자가 다른 이유를 `features/transactions/PrivateSumNote` 로 본인에게만 안내한다 (API: 달력 `privateIncome/Expense`, 대시보드 카드 `myPrivateIncome/Expense`)
- 거래 등록의 "저장하고 같은 날 계속 등록": 저장 후 날짜·구분·카테고리·결제자는 두고 금액·거래명·메모만 비워 같은 화면(`?date=`)에 머문다

### 1.4 소개 랜딩 페이지 (D-30, 2026-11-10)

SPA 밖의 **정적 페이지** `frontend/public/landing/index.html`. Vite 가 그대로 `dist/landing/` 으로 복사한다.

- 주소: `/landing/index.html` (개발 서버·Nginx 모두 `/landing/` 디렉터리 주소는 SPA 로 넘기므로 파일 이름까지 쓴다)
- 진입: 비로그인으로 `/` 에 오면 `RequireAuth` 가 랜딩으로 전체 페이지 이동(`AuthGuards.tsx` 의 `GoToLanding`). 로그인 상태의 `/` 는 대시보드 그대로, 다른 보호 경로는 기존처럼 `/login?redirect=`
- 버튼: "가계부 만들기" → `/signup`, "로그인" → `/login`
- 공유·검색: `canonical`·`og:url`·`og:image`(`landing/share.jpg`)는 운영 주소로 적혀 있다. `public/robots.txt` 는 랜딩·`/terms`·`/privacy` 만 허용하고 나머지(가계부 화면, 인증·초대 링크)는 막는다. `public/sitemap.xml` 에 같은 세 주소. 도메인을 바꾸면 DEPLOYMENT §8 목록대로 함께 바꾼다 (2026-11-25)
- 제작: taste-skill(`design-taste-frontend`). 배정 결과 — 히어로 split, 효과 silk-folds(히어로 프레임), 카드 바탕 fluted-glass, 연출 liquid-type(`#private`), 내비 nav-centre, 푸터 footer-statement + close-word, 버튼 tonal
- 디자인: 앱 라이트 테마와 같은 팔레트(white-mint-tiles)와 서체(Manrope + 한글 Pretendard). **라이트 한 가지로 고정** — 앱의 테마 설정·시스템 다크 모드를 따르지 않는다(설계한 화면 하나로 보여주기 위해, D-30)
- 키트: `public/landing/assets/` 는 taste-skill 의 런타임 파일 일부를 복사한 것(MIT, `assets/LICENSE-taste-skill.txt`). **키트 파일은 고치지 않는다** — 페이지 전용 CSS 는 `index.html` 의 `<style>` 에만
- 문구 규칙: 가격·"무료"는 정책이 정해질 때까지 쓰지 않는다. 화면 속 예시 금액은 실제 정책(원 단위 분할, 나머지는 결제자, 송금 ≤ N−1회)으로 계산한 값이다 — 숫자를 바꾸면 결제 합계 = 부담 합계, 정산 송금액을 다시 맞춘다
- 수정 후 점검 (프로젝트 루트, 결과는 `.taste-skill/` 에 저장되고 git 제외):

```bash
S=.claude/skills/design-taste-frontend
node $S/scripts/copy-lint.mjs frontend/public/landing/index.html --kind software
node $S/assets/layout/check.mjs --url frontend/public/landing/index.html --profile .taste-skill/chrome-check --sizes 1440x900,1024x768,820x1180,768x1024,390x844
node $S/scripts/consistency.mjs frontend/public/landing/index.html --widths 1440,1024,820,768,390 --rhythm-widths 1440,820,768,390 --profile .taste-skill/chrome-check --page software --category "공유 가계부 웹 앱" --primary "가계부 만들기"
node $S/scripts/perf.mjs frontend/public/landing/index.html --profile .taste-skill/chrome-check
```

  `consistency.mjs` 는 페이지 폴더에도 `.taste-skill/` 을 만든다 — 커밋 전에 지운다(`.gitignore` 로 제외되어 있음). 2026-11-10 기준: gate PASS(면제 1건: 한글 제목에 맞지 않는 hero-lines 스트레스 테스트), 5개 화면 폭 FAIL 0건, perf 는 한글 웹폰트 용량(약 434KB)만 FAIL — 앱과 서체를 통일하기 위해 유지(D-30)

### 1.5 설치형 웹앱 PWA (D-33, 2026-11-11)

스토어 앱 없이 휴대폰 홈 화면에 설치해 주소창 없는 전체 화면으로 쓴다.

| 파일 | 역할 |
|---|---|
| `public/manifest.webmanifest` | 앱 이름·아이콘·`start_url: /`·`display: standalone`·색(`#f3f3f3` = 라이트 canvas) |
| `public/icons/` | `icon-192`, `icon-512`(둥근 모서리, any), `icon-maskable-512`(꽉 찬 사각, 안드로이드 모양 자르기용), `apple-touch-icon`(180, 아이폰 홈 화면) — `favicon.svg` 로 그렸다 |
| `public/sw.js` | 설치 조건용 최소 서비스 워커. **캐시·fetch 핸들러 없음** — 데이터를 기기에 남기지 않는다. 캐시를 넣으려면 D-33 변경(사용자 확인)이 먼저 |
| `src/lib/pwa.ts` | `registerServiceWorker()`(운영 빌드에서만), `isInstalledApp()` |
| `index.html`, `public/landing/index.html` | manifest·apple-touch-icon 링크 — 랜딩에서 설치해도 앱(`/`)으로 열린다 |

- 설치한 앱으로 열면 비로그인이어도 랜딩 대신 로그인 화면(`AuthGuards.tsx`의 `isInstalledApp()`)
- **설치 버튼** (`features/pwa/`): 대시보드 상단 안내 띠(`InstallBanner`, 닫으면 그 기기에서 다시 안 뜸 — `installStore.bannerDismissed`), 설정의 "앱 설치" 카드, 로그인 화면 아래 "앱으로 설치하기". 셋 다 `useInstallApp()` 하나로 동작한다
    - 크롬·삼성 인터넷·엣지: `beforeinstallprompt` 를 앱 시작 때(`listenInstallPrompt`) 받아 두었다가 버튼에서 브라우저 설치 창을 띄운다
    - 안드로이드인데 그 이벤트가 안 오면(삼성 인터넷, 설치 창을 한 번 닫음 등): 메뉴로 추가하는 안내 창 — 삼성 인터넷(≡ → 현재 페이지 추가)·그 밖(⋮ → 홈 화면에 추가)을 UA 로 나눈다 (D-47)
    - 아이폰: 설치 창이 없어 "공유 → 홈 화면에 추가" 안내 창(`InstallGuideDialog`). Safari 는 iOS 26 부터 공유 버튼이 ⋯ 메뉴 안, 크롬 등은 주소창 공유 버튼
    - 카카오톡·네이버 등 앱 안 브라우저(UA 의 `KAKAOTALK`, `NAVER(inapp`, `; wv)` 등): "기본 브라우저로 열기" 버튼(`lib/pwa.ts` 의 `externalBrowserUrl` — 카카오톡 `kakaotalk://web/openExternal`, 안드로이드 intent 주소) + 메뉴 안내 + 주소 복사. 아이폰의 네이버 앱 등은 열기 주소가 없어 안내만
    - 이미 설치한 앱으로 열었거나 설치할 수 없는 브라우저면 안내 띠·로그인 링크는 숨기고, 설정 카드만 이유를 안내한다
    - "이 기기에 설치함"은 `installStore.installed` 에 기억한다(D-47): 설치를 마쳤거나(`appinstalled`) 설치한 앱으로 열린 적이 있으면 true, 브라우저가 설치 창 이벤트를 다시 보내면(앱을 지움) false. 안드로이드는 앱과 브라우저가 저장소를 같이 써서 브라우저 탭에서 안내가 다시 뜨지 않는다. 설정 카드는 "다시 설치" 버튼을 남긴다. 아이폰은 앱과 Safari 저장소가 따로라 해당 없음
    - 화면 점검 시 헤드리스 크롬은 실제로 `beforeinstallprompt` 를 보내므로, 아이폰·인앱 안내를 보려면 그 이벤트를 막고 UA 를 바꿔서 본다
- 아이폰은 공유 → "홈 화면에 추가"로 설치한다(iOS 16.4 부터 크롬 등 다른 브라우저도 가능, Safari 가 가장 확실). 설치한 앱은 Safari 와 쿠키를 공유하지 않아 처음 한 번 다시 로그인한다
- 점검: 운영 빌드(`npm run build && npx vite preview`)를 크롬으로 열어 DevTools → Application → Manifest 의 "Installability" 오류가 없는지 본다 (CDP `Page.getInstallabilityErrors` 가 빈 배열)

## 2. 개발 환경

| 도구 | 버전 | 비고 |
|---|---|---|
| JDK | **21** (Gradle toolchain) | 시스템 기본 JDK가 17이어도 Gradle이 `~/.jdks` 등에서 21을 자동 탐지 |
| Gradle | 8.14.4 (wrapper) | `backend/gradlew` |
| Spring Boot | 3.5.16 | D-23 |
| springdoc-openapi | 2.8.17 | Boot 3.5 호환 라인 |
| PostgreSQL | 17 (Supabase) | 테스트는 Zonky embedded-postgres(실제 PG 바이너리, Docker 불필요) |
| Node.js | 24.x / npm 11 | |
| React / Vite / TS | 19 / 7 / 5.9 | 최신 메이저(Vite 8, TS 7, Router 8)는 생태계 호환 안정화 전이라 보류 |
| React Router / TanStack Query / Zustand / Axios / Tailwind | 7 / 5 / 5 / 1 / 4 | |
| ESLint / typescript-eslint | 10 / 8 | ESLint 9 는 지원 종료 |

### 2.1 Supabase 준비 (최초 1회)
1. https://supabase.com 에서 프로젝트 생성 (Region: Northeast Asia (Seoul) 권장). DB 비밀번호를 안전하게 보관
2. **Project Settings → Data API**: Data API 비활성화 권장 (D-22, 이 서비스는 Spring 백엔드만 DB에 접근)
3. 상단 **Connect** → **Session pooler** 연결 정보 확인 (Direct connection은 IPv6 전용이라 일반 환경에서 접속 불가)
   - Host: `aws-?-<region>.pooler.supabase.com`, Port: `5432`, User: `postgres.<project-ref>`, DB: `postgres`
4. 프로젝트 루트 `.env.example`을 `.env`로 복사 후 값 입력
   ```
   DB_URL=jdbc:postgresql://aws-?-ap-northeast-2.pooler.supabase.com:5432/postgres?sslmode=require
   DB_USERNAME=postgres.<project-ref>
   DB_PASSWORD=<비밀번호>
   ```
5. 스키마 `ledger`와 테이블은 백엔드 기동 시 Flyway가 생성한다(STEP 2부터)

주의
- Transaction pooler(6543)는 prepared statement 제약이 있어 사용하지 않는다
- 무료 플랜은 7일 미사용 시 일시정지 → 대시보드에서 Restore
- Session pooler 동시 연결 수가 작으므로 Hikari `maximum-pool-size`는 5로 제한

### 2.2 실행

```bash
# Backend (프로젝트 루트의 .env 를 자동으로 읽음)
cd backend
./gradlew bootRun            # http://localhost:8080, Swagger: /swagger-ui/index.html
./gradlew test               # 외부 DB 불필요

# Frontend
cd frontend
npm install
npm run dev                  # http://localhost:5173 (/api → 8080 프록시)
npm run build && npm run lint

# E2E 통합 점검 (백엔드·프론트 실행 중일 때, 프로젝트 루트에서)
node e2e/run.mjs
```

`docker-compose.yml`은 Docker를 사용할 수 있는 환경(다른 개발자 PC, CI)에서 로컬 PostgreSQL을 띄우기 위한 **선택 사항**이다. 현재 개발 PC에서는 사용하지 않는다.

### 2.3 환경 변수

| 변수 | 필수 | 설명 |
|---|---|---|
| `DB_URL` / `DB_USERNAME` / `DB_PASSWORD` | ✅ | Supabase Session pooler |
| `JWT_SECRET` | ✅ (STEP 3) | Base64 인코딩 256bit 이상 난수. `openssl rand -base64 48` |
| `JWT_ACCESS_TTL` / `JWT_REFRESH_TTL` | | 기본 30m / 14d |
| `CORS_ALLOWED_ORIGINS` | | 기본 `http://localhost:5173` |
| `APP_PUBLIC_URL` | 운영 ✅ | 메일 속 링크의 기준 주소. 기본 `http://localhost:5173` |
| `MAIL_HOST` / `MAIL_PORT` / `MAIL_USERNAME` / `MAIL_PASSWORD` / `MAIL_FROM` | 운영 ✅ | SMTP (D-31). 개발에서 비우면 메일 대신 **백엔드 로그에 재설정 링크**가 찍힌다. 운영(prod)은 없으면 기동 실패 |
| `SPRING_PROFILES_ACTIVE` | | `local`(기본) / `prod` |
| `VITE_API_BASE_URL` | | 프론트 API 주소. 기본 `/api/v1` |

비밀값은 `.env`(gitignore)에만 둔다. 코드·`application.yml`·문서에 실제 값을 쓰지 않는다.

## 3. 테스트 전략

| 종류 | 도구 | 대상 |
|---|---|---|
| 단위 | JUnit 5, AssertJ, Mockito | 부담액 분할, 정산 상계, 권한 판정, 예산 계산 |
| 웹 슬라이스 | `@WebMvcTest` | 요청 검증, 응답 형식, 예외 매핑 |
| 통합 | `@SpringBootTest` + Zonky embedded PostgreSQL + Flyway | 실제 스키마·제약조건·쿼리, 권한(PRIVATE 비노출) |
| 보안 | 통합 테스트 | 비구성원 404, MEMBER→ADMIN API 403, 토큰 위조·만료 |
| 프론트 | `tsc`, ESLint | |
| E2E (실제 서버) | `node e2e/run.mjs` — Node 내장 fetch·WebSocket(Chrome DevTools Protocol), 외부 의존성 없음 | 전체 기능 시나리오 46개 + 보안 매트릭스(비구성원 404·비로그인 401·PRIVATE 유출 검사) + 17개 화면 × 모바일·PC 화면 점검. 상세: [e2e/README.md](../e2e/README.md) |

## 3-1. 브랜치·버전·배포 흐름 (2026-11-19부터)

`main` = 운영 서버에 올라가 있는 상태. **main 에 직접 커밋하지 않는다.**

| 단계 | 하는 일 |
|---|---|
| 1. 브랜치 | main 최신에서 작업 브랜치를 딴다. `feature/<기능>`(예: `feature/sms-import`), `fix/<문제>`, `docs/<문서>`, `chore/<정리>` |
| 2. 커밋 | 작은 단위로 커밋. 제목은 한국어로 무엇이 바뀌었는지, 결정 사항이면 `(D-xx)` |
| 3. 검증 | `./gradlew build`(테스트 포함), `npm run lint && npm run build` 통과 |
| 4. PR | 브랜치를 올리고 main 으로 PR. 본문 = 바뀐 것 / DB 변경 / 테스트 결과 / 배포 시 할 일(nginx·환경 변수 등) |
| 5. 합치기 | 검증 통과 후 **사용자가 PR 을 확인하고 직접** squash merge(PR 하나 = main 커밋 하나), 작업 브랜치 삭제 |
| 6. 태그 | 배포할 main 커밋에 주석 태그 `git tag -a vX.Y.Z -m "<요약>"` → `git push origin vX.Y.Z` |
| 7. 배포 | 그 태그 기준으로 빌드해 배포 ([DEPLOYMENT.md §7](DEPLOYMENT.md)). 문제 있으면 이전 태그로 되돌린다 |

**버전 번호** `vMAJOR.MINOR.PATCH`
- MAJOR: 큰 단계(V1 → V2)
- MINOR: 기능 추가
- PATCH: 버그 수정만
- 큰 단계를 나눠 배포하는 중이면 `-beta.N` (예: V2.0 3단계 전까지 `v2.0.0-beta.N`, 모두 끝나면 `v2.0.0`)

**지난 태그**

| 태그 | 내용 |
|---|---|
| `v1.0.0` | 첫 운영 배포 (MVP + 랜딩·비밀번호 재설정·약관) |
| `v1.1.0` | 설치형 웹앱 |
| `v1.2.0` | 달력 개선, 나만 보기 복원 (V1 마지막) |
| `v2.0.0-beta.1` | 간편 로그인, 서비스 이름 같이가 |
| `v2.0.0-beta.2` | 명세서 파일 가져오기 |
| `v2.1.0-beta.1` | 카테고리 관리: 세부 항목·기본 카테고리 숨기기 (D-40, V7) |
| `v2.1.0-beta.2` | PC 사이드바에 명세서 가져오기 메뉴 추가 |
| `v2.1.0-beta.3` | 상세 예산: 매달 이어지는 예산·구성원별 예산·세부 항목 사용액 (D-41, V8) |
| `v2.1.0-beta.4` | 통계 카테고리 → 거래 목록, "내 나만 보기 포함" 스위치 (D-42) |
| `v2.1.0-beta.5` | 로그인하면 마지막으로 기록한 가계부로, 홈에서 그 가계부 먼저 (D-43) |
| `v2.1.0-beta.6` | 홈은 지금 가계부 유형(개인/공유)만 보여 주기 (D-44) |
| `v2.1.0-beta.7` | 예산 상위·세부 연결: 상위 = 세부 합계 + 여유분, 월 전체 = 카테고리 합계 + 여유분 (D-45) |
| `v2.1.0-beta.8` | 거래 목록에서 여러 건 골라 공개 범위 한꺼번에 바꾸기 (D-46) |
| `v2.1.0-beta.9` | 작은 화면 글자 겹침·줄바꿈 정리, 삼성 인터넷·Safari·네이버/카카오 앱 설치 안내 (D-47) |
| `v2.1.0-beta.10` | 출시 전 보안 보강: 인코딩 주소 IP 제한 우회 차단, 초대 횟수 제한, 명세서 파일 메모리 상한, CSP 등 보안 헤더, 정산 상세의 볼 수 없게 된 거래 가리기 (D-48·D-49). 가입 이메일 인증, 만 14세 이상 확인, 개인정보처리방침 갱신 (D-50·D-51·D-52, V9) |
| `v2.1.0-beta.11` | 검색 노출 정리: robots.txt·sitemap.xml (프론트만) |
| `v2.1.0-beta.12` | 인증하지 않은 가입 계정 7일 뒤 삭제, 2일 전 안내, 기존 미인증 계정에 인증 요청 메일 한 번 (D-53, V10) |
| `v2.1.0-beta.13` | 결제 문자 붙여넣기·안드로이드 공유받기로 거래 가져오기 (D-54, DB 변경 없음, nginx `/share` 추가) |
| `v2.1.0-beta.14` | 공유 가계부 달력에 ‘내 나만 보기 포함’ 스위치 (홈·통계와 같은 설정, D-42 보완) |

## 4. 단계별 구현 계획

| STEP | 내용 | 산출물 | 완료 기준 |
|---|---|---|---|
| 1 ✅ | 초기 설정 | 프로젝트 골격, 공통 응답·예외, Security 골격, Flyway·Swagger 설정, 프론트 골격(레이아웃·라우팅·디자인 토큰), 문서 | backend build/test, frontend build/lint 통과 |
| 2 ✅ | DB 구축 | `V1__init_schema.sql`, `V2__seed_data.sql`, `schema.sql`/`data.sql` 스냅샷, JPA Entity·Repository | 임베디드 PG에서 마이그레이션 + `ddl-auto=validate` 통과, Supabase 적용 |
| 3 ✅ | 인증·회원 | 회원가입(+개인 가계부), 로그인, JWT·Refresh 회전, 내 정보, 탈퇴 / 로그인·회원가입 화면 | 인증 통합 테스트 |
| 4 ✅ | 가계부·구성원 | 공유 가계부 CRUD, 초대(코드·지정), 구성원·권한 / 스위처·구성원 화면 | 권한 테스트(개인 가계부 초대 불가, 마지막 ADMIN 등) |
| 5 ✅ | 거래 | 거래 CRUD, 부담 분할, 가시성, 필터·검색, 달력 / 거래 목록·등록·상세·달력 화면 | PRIVATE 비노출 테스트, 분할 합계 테스트 |
| 6 ✅ | 대시보드·통계 | 대시보드, 월별·카테고리·구성원 통계 / 화면·차트 | 집계 정확성 테스트 |
| 7 ✅ | 예산·정산 | 월·카테고리 예산, 정산 미리보기·요청·완료·취소, 거래 잠금 / 화면 | 정산 계산·잠금·동시성 테스트 |
| 8 ✅ | 테스트·배포 (E2E 점검, 로그인 무차별 대입 방어, 배포 가이드 [DEPLOYMENT.md](DEPLOYMENT.md)) | 보안·통합 테스트 보강, 반응형 점검, 배포 문서 | 전체 테스트 통과 |
| 마무리 ✅ | 소개 랜딩 페이지 (§1.4) | `frontend/public/landing/`, 비로그인 `/` → 랜딩 | taste-skill gate PASS, frontend build/lint 통과 |

각 STEP 완료 시 보고: 구현 기능 / 생성·수정 파일 / DB 변경 / 실행·테스트 결과 / 문제와 해결 / 다음 작업.
