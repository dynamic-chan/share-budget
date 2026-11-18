# 같이가 — 함께 쓰는 공유 가계부

> 코드명 Shared Ledger. 서비스: https://dynamic-share.duckdns.org

개인 가계부와 여러 개의 공유 가계부를 하나의 계정에서 관리하는 반응형 웹 서비스입니다.
커플·부부·가족·친구가 함께 수입과 지출을 기록하고, 예산·통계를 확인하고, 공동 지출을 정산할 수 있습니다.

> 현재 상태: **MVP 기능 + STEP 8(테스트·배포) + 소개 랜딩 페이지 완료.**
> 배포 준비: [docs/DEPLOY-CHECKLIST.md](docs/DEPLOY-CHECKLIST.md) (직접 할 일) → [docs/DEPLOYMENT.md](docs/DEPLOYMENT.md)
> 랜딩: 개발 서버 `http://localhost:5173/landing/index.html` (비로그인으로 `/` 에 오면 자동 이동) — [DEVELOPMENT.md §1.4](docs/DEVELOPMENT.md)

## 주요 기능 (MVP)

- 이메일 회원가입·로그인(JWT), 가입 시 개인 가계부 자동 생성
- 여러 공유 가계부 생성, 초대 코드/링크로 참여, ADMIN·MEMBER 권한
- 수입·지출 관리, 작성자와 결제자 구분, 거래별 부담자·부담액(1/N·비율·금액 지정)
- 개인(PRIVATE) 거래는 작성자 외에는 서버 단에서 비공개
- 월별 달력·거래 목록·필터, 통합 대시보드(개인/공유 영역 분리)
- 월·카테고리 예산, 기본 통계, 정산(송금 최소화, 이력 보존)

## 기술 스택

| 영역 | 스택 |
|---|---|
| Backend | Java 21, Spring Boot 3.5, Spring Security(JWT), Spring Data JPA, Flyway, springdoc-openapi |
| Frontend | React 19, TypeScript, Vite 7, React Router 7, TanStack Query 5, Zustand 5, Axios, Tailwind CSS 4 |
| Database | PostgreSQL 17 (Supabase), 스키마 `ledger` |
| Test | JUnit 5, MockMvc, Zonky embedded PostgreSQL (Docker 불필요) |

## 디렉터리 구조

```
.
├── backend/            Spring Boot API (Gradle)
├── frontend/           React SPA (Vite) — public/landing/ 은 소개 랜딩(정적 페이지)
├── database/
│   ├── schema.sql      전체 스키마 스냅샷
│   ├── data.sql        초기 데이터 스냅샷
│   └── migration/      Flyway 마이그레이션 원본 (V{n}__*.sql)
├── docs/               요구사항·DB·ERD·API·개발 문서
├── docker-compose.yml  (선택) 로컬 PostgreSQL
├── CLAUDE.md           개발 규칙·핵심 정책
└── README.md
```

## 빠른 시작

처음 받아서 내 PC에서 실행하기까지. 터미널 2개(백엔드·프론트)를 쓴다.

### 준비물

| 항목 | 버전 | 비고 |
|---|---|---|
| JDK | 21 권장 (17 이상이면 Gradle 실행 가능) | 빌드는 Gradle toolchain 으로 JDK 21 사용 |
| Node.js | 20.19+ 또는 22.12+ | |
| Supabase 프로젝트 | 무료 플랜 가능 | 테이블은 백엔드 첫 실행 때 Flyway 가 `ledger` 스키마에 만든다 ([DEVELOPMENT.md §2.1](docs/DEVELOPMENT.md)) |

Docker 는 필요 없다.

### 1. 받기

```bash
git clone https://github.com/dynamic-chan/share-budget.git
cd share-budget
```

### 2. 환경변수 (`.env`, 프로젝트 루트)

```bash
cp .env.example .env
```

`.env` 에서 아래 4개만 채우면 된다. `.env` 는 git 에 올라가지 않는다.

| 키 | 값 |
|---|---|
| `DB_URL` | Supabase → Connect → **Session pooler** 의 호스트로 `jdbc:postgresql://<호스트>:5432/postgres?sslmode=require` |
| `DB_USERNAME` | `postgres.<project-ref>` |
| `DB_PASSWORD` | Supabase DB 비밀번호 |
| `JWT_SECRET` | 아래 명령으로 만든 값 (비어 있으면 백엔드가 기동하지 않는다) |

```bash
node -e "console.log(require('crypto').randomBytes(48).toString('base64'))"
```

메일(`MAIL_*`)은 비워 둬도 된다 — 개발 중에는 비밀번호 재설정 메일 대신 **백엔드 로그에 재설정 링크**가 찍힌다.

### 3. 백엔드 실행 (터미널 1)

```bash
cd backend
./gradlew bootRun        # Windows PowerShell·cmd: .\gradlew.bat bootRun
```

`Started SharedLedgerApplication` 이 보이면 준비 완료 → http://localhost:8080/api/v1/system/ping 이 `"status":"ok"`.
API 문서(Swagger): http://localhost:8080/swagger-ui.html

### 4. 프론트 실행 (터미널 2, 프로젝트 루트에서)

```bash
cd frontend
npm install              # 처음 한 번
npm run dev
```

### 5. 써 보기

http://localhost:5173 을 연다.

1. 로그인 전이라 **소개 랜딩**이 먼저 보인다 → "가계부 만들기"
2. 회원가입(약관 동의 필수) → 개인 가계부가 자동으로 생기고 대시보드로 이동
3. 사이드바(모바일은 상단) 가계부 스위처 → "새 공유 가계부" → 구성원 화면에서 초대 링크 만들기
4. 다른 브라우저(또는 시크릿 창)에서 다른 계정으로 가입 후 초대 링크를 열어 참여 → 거래 등록·정산 확인

### 자주 막히는 곳

| 증상 | 확인 |
|---|---|
| `JWT_SECRET 환경변수가 설정되지 않았습니다` | `.env` 의 `JWT_SECRET` 이 비어 있음 (2단계) |
| DB 연결 실패 / 타임아웃 | Supabase 무료 프로젝트가 7일 미사용으로 **일시정지** → 대시보드에서 Restore. `DB_URL` 이 Session pooler(5432) 인지 확인 |
| `Port 8080 was already in use` | 이미 떠 있는 백엔드를 끄거나 `.env` 에 `SERVER_PORT=다른 포트` (프론트 프록시 대상도 `frontend/vite.config.ts` 에서 함께 변경) |
| 화면은 뜨는데 로그인·가입이 실패 | 백엔드가 실행 중인지(3단계), 브라우저 개발자 도구 Network 탭에서 `/api` 요청 응답 확인 |
| 비밀번호 재설정 메일이 안 옴 | 개발 중에는 정상 — 백엔드 터미널 로그의 `reset-password#token=` 링크를 연다 |

### 테스트

```bash
cd backend && ./gradlew test                  # 외부 DB 없이 실행 (embedded PostgreSQL 17)
cd frontend && npm run lint && npm run build
node e2e/run.mjs                              # 프로젝트 루트에서, 백엔드·프론트 실행 중일 때 (운영 DB 대상 금지)
```

## 문서

- [요구사항·정책 결정 사항](docs/REQUIREMENTS.md)
- [DB 상세 설계](docs/DATABASE.md) · [ERD](docs/ERD.md)
- [API 설계](docs/API.md)
- [아키텍처·개발 환경·구현 계획](docs/DEVELOPMENT.md)
- [배포 가이드](docs/DEPLOYMENT.md) · [배포 전 직접 할 일](docs/DEPLOY-CHECKLIST.md) · 설정 예시 [deploy/](deploy)
