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
- 테마: `<html data-theme="light|dark">`, 없으면 시스템 설정. 원본은 서버 `user_settings.theme`, 깜빡임 방지용으로 `localStorage` 에도 저장(`lib/theme.ts`, `index.html` 인라인 스크립트). 설정 > 화면 테마에서 변경
- 차트는 텍스트 값 + 보조 막대(`BarList`). 색에만 의존하지 않는다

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

각 STEP 완료 시 보고: 구현 기능 / 생성·수정 파일 / DB 변경 / 실행·테스트 결과 / 문제와 해결 / 다음 작업.
