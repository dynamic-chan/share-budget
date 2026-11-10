# Shared Ledger — 공유 가계부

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

사전 요구: JDK 17 이상(빌드는 Gradle toolchain 으로 JDK 21 사용), Node.js 20.19+ / 22.12+, Supabase 프로젝트

```bash
# 1) 환경변수
cp .env.example .env          # Supabase Session pooler 접속 정보 입력 (docs/DEVELOPMENT.md 2.1)

# 2) Backend  → http://localhost:8080 , Swagger: /swagger-ui.html
cd backend
./gradlew bootRun             # Windows: gradlew.bat bootRun

# 3) Frontend → http://localhost:5173
cd frontend
npm install
npm run dev
```

테스트

```bash
cd backend && ./gradlew test        # 외부 DB 없이 실행 (embedded PostgreSQL 17)
cd frontend && npm run lint && npm run build
node e2e/run.mjs                    # 실제 서버 대상 E2E (서버 실행 중일 때)
```

## 문서

- [요구사항·정책 결정 사항](docs/REQUIREMENTS.md)
- [DB 상세 설계](docs/DATABASE.md) · [ERD](docs/ERD.md)
- [API 설계](docs/API.md)
- [아키텍처·개발 환경·구현 계획](docs/DEVELOPMENT.md)
- [배포 가이드](docs/DEPLOYMENT.md) · 설정 예시 [deploy/](deploy)
