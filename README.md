<div align="center">

<img src="frontend/public/icons/icon-192.png" width="96" alt="같이가 아이콘" />

# 같이가

**커플·가족·친구와 함께 쓰는 공유 가계부**

개인 가계부와 여러 공유 가계부를 한 계정에서 쓰고,<br/>
누가 결제했고 누가 얼마나 부담하는지 적으면 정산 송금액까지 원 단위로 계산합니다.

[**서비스 바로가기 →**](https://dynamic-share.duckdns.org) &nbsp;·&nbsp; [릴리스 노트](https://github.com/dynamic-chan/share-budget/releases) &nbsp;·&nbsp; [요구사항·정책](docs/REQUIREMENTS.md)

![Spring Boot](https://img.shields.io/badge/Spring_Boot-3.5-6DB33F?logo=springboot&logoColor=white)
![Java](https://img.shields.io/badge/Java-21-E76F00?logo=openjdk&logoColor=white)
![React](https://img.shields.io/badge/React-19-149ECA?logo=react&logoColor=white)
![TypeScript](https://img.shields.io/badge/TypeScript-5.9-3178C6?logo=typescript&logoColor=white)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL-17-4169E1?logo=postgresql&logoColor=white)
![PWA](https://img.shields.io/badge/PWA-설치형_웹앱-0E9F6E)

<img src="docs/images/desktop-dashboard.png" alt="PC 대시보드: 개인 가계부와 공유 가계부를 따로 집계" width="900" />

</div>

<br/>

## 이런 분께

- **부부·커플** — 생활비는 같이, 개인 용돈은 따로. 한 앱에서 둘 다
- **가족·룸메이트** — 장보기·관리비를 누가 냈는지 쌓아 두고 월말에 한 번에 정산
- **친구 모임·여행** — 모임마다 공유 가계부를 따로 만들고 초대 링크로 참여

## 화면

| 달력 | 거래 내역 | 정산 |
|:---:|:---:|:---:|
| <img src="docs/images/mobile-calendar.png" width="240" alt="달력" /> | <img src="docs/images/mobile-transactions.png" width="240" alt="거래 내역" /> | <img src="docs/images/mobile-settlement.png" width="240" alt="정산 상세" /> |
| 날짜별 지출을 한눈에.<br/>나만 보기 금액은 따로 표시 | 결제자·카테고리·공개 범위로 거르고 검색 | 결제 − 부담 = 받을 돈.<br/>송금 횟수를 최소로 |

| 통계 | 예산 | 명세서 가져오기 |
|:---:|:---:|:---:|
| <img src="docs/images/mobile-stats.png" width="240" alt="통계" /> | <img src="docs/images/mobile-budgets.png" width="240" alt="예산" /> | <img src="docs/images/mobile-import.png" width="240" alt="명세서 가져오기 미리보기" /> |
| 카테고리별 지출과 전월 대비 | 월 전체·카테고리 예산과 남은 금액 | 카드사 엑셀·CSV를 올리면<br/>중복·취소를 걸러 미리보기 |

<details>
<summary><b>다크 모드 · PC 화면 더 보기</b></summary>
<br/>

| 다크 모드 | 홈 (모바일) |
|:---:|:---:|
| <img src="docs/images/mobile-calendar-dark.png" width="240" alt="다크 모드 달력" /> | <img src="docs/images/mobile-dashboard.png" width="240" alt="모바일 홈" /> |

<img src="docs/images/desktop-calendar.png" alt="PC 달력" width="900" />

</details>

> 화면 속 인물·금액은 개발 서버에서 만든 가상 데이터입니다.

## 주요 기능

### 가계부
- **개인 가계부 + 여러 공유 가계부** — 가입하면 개인 가계부가 생기고, 공유 가계부는 원하는 만큼 만들 수 있어요
- **초대 코드·링크로 참여**, 가계부마다 관리자(ADMIN)·구성원(MEMBER) 권한을 따로 둬요
- **가계부끼리 금액을 섞지 않아요** — 홈에서도 개인·공유 가계부를 각각 집계합니다

### 거래와 정산
- **작성자 ≠ 결제자** — 대신 결제한 거래도 그대로 기록
- **부담액 나누기** — 1/N · 비율 · 금액 지정. 원 단위로 나누고 남는 1원은 결제자 몫
- **나만 보기** — 공유 가계부 안에서도 나만 보는 거래. 서버에서 막기 때문에 다른 구성원의 목록·통계·정산 어디에도 나오지 않아요
- **정산** — 기간을 고르면 누가 누구에게 얼마를 보내면 되는지 계산. 송금 횟수를 최소로 줄이고, 정산에 들어간 거래는 잠기며 이력이 남아요

### 기록을 쉽게
- **명세서 파일 가져오기** (V2.0) — 카드·은행 엑셀(xlsx)·CSV를 올리면 열을 자동으로 찾고, 이미 있는 거래는 '중복 의심', 취소·환불은 따로 표시. 가맹점별 카테고리를 기억하고, 방금 가져온 묶음은 되돌릴 수 있어요
- **간편 로그인** (V2.0) — 카카오·구글. 이메일 가입도 그대로 지원
- **설치형 웹앱(PWA)** — 홈 화면에 추가하면 앱처럼 열려요. 가계부 데이터는 기기에 캐시하지 않아요

### 보기
- 월별 **달력** · **거래 목록**(검색·필터) · **통계**(카테고리별, 전월 대비) · **예산**(월·카테고리)
- 모바일 우선 반응형, **라이트·다크 모드**

## 버전

| 버전 | 내용 |
|---|---|
| `v2.0.0-beta.2` | 명세서 파일 가져오기 (현재 운영) |
| `v2.0.0-beta.1` | 간편 로그인(카카오·구글), 서비스 이름 '같이가' |
| `v1.2.0` | 달력 개선, 나만 보기 복원 |
| `v1.1.0` | 설치형 웹앱(PWA) |
| `v1.0.0` | 첫 운영 배포 — 가계부·거래·부담액·예산·통계·정산 |

자세한 내용은 [Releases](https://github.com/dynamic-chan/share-budget/releases), 브랜치·태그 규칙은 [DEVELOPMENT.md §3-1](docs/DEVELOPMENT.md).

---

## 개발자용

### 기술 스택

| 영역 | 스택 |
|---|---|
| Backend | Java 21, Spring Boot 3.5, Spring Security(JWT, OAuth2 PKCE), Spring Data JPA, Flyway, springdoc-openapi |
| Frontend | React 19, TypeScript 5.9, Vite 7, React Router 7, TanStack Query 5, Zustand 5, Axios, Tailwind CSS 4 |
| Database | PostgreSQL 17 (Supabase), 스키마 `ledger` |
| Test | JUnit 5, MockMvc, Zonky embedded PostgreSQL (Docker 불필요), 자체 E2E 스크립트(`e2e/`) |
| 운영 | AWS EC2 + nginx, systemd, Let's Encrypt — [배포 가이드](docs/DEPLOYMENT.md) |

### 디렉터리 구조

```
.
├── backend/            Spring Boot API (Gradle)
├── frontend/           React SPA (Vite) — public/landing/ 은 소개 랜딩(정적 페이지)
├── database/
│   ├── schema.sql      전체 스키마 스냅샷
│   ├── data.sql        초기 데이터 스냅샷
│   └── migration/      Flyway 마이그레이션 원본 (V{n}__*.sql)
├── deploy/             nginx·systemd 설정 예시
├── e2e/                통합 점검 스크립트 (기능·보안 매트릭스·화면)
├── docs/               요구사항·DB·ERD·API·개발·배포 문서, images/ 는 README 화면
├── branding/           앱 아이콘 원본과 생성 스크립트
├── docker-compose.yml  (선택) 로컬 PostgreSQL
├── CLAUDE.md           개발 규칙·핵심 정책
└── README.md
```

### 빠른 시작

처음 받아서 내 PC에서 실행하기까지. 터미널 2개(백엔드·프론트)를 쓴다.

#### 준비물

| 항목 | 버전 | 비고 |
|---|---|---|
| JDK | 21 권장 (17 이상이면 Gradle 실행 가능) | 빌드는 Gradle toolchain 으로 JDK 21 사용 |
| Node.js | 20.19+ 또는 22.12+ | |
| Supabase 프로젝트 | 무료 플랜 가능 | 테이블은 백엔드 첫 실행 때 Flyway 가 `ledger` 스키마에 만든다 ([DEVELOPMENT.md §2.1](docs/DEVELOPMENT.md)) |

Docker 는 필요 없다.

#### 1. 받기

```bash
git clone https://github.com/dynamic-chan/share-budget.git
cd share-budget
```

#### 2. 환경변수 (`.env`, 프로젝트 루트)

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
간편 로그인 키(`KAKAO_*`·`GOOGLE_*`)가 없으면 카카오·구글 버튼이 자동으로 숨겨진다.

#### 3. 백엔드 실행 (터미널 1)

```bash
cd backend
./gradlew bootRun        # Windows PowerShell·cmd: .\gradlew.bat bootRun
```

`Started SharedLedgerApplication` 이 보이면 준비 완료 → http://localhost:8080/api/v1/system/ping 이 `"status":"ok"`.
API 문서(Swagger): http://localhost:8080/swagger-ui.html

#### 4. 프론트 실행 (터미널 2, 프로젝트 루트에서)

```bash
cd frontend
npm install              # 처음 한 번
npm run dev
```

#### 5. 써 보기

http://localhost:5173 을 연다.

1. 로그인 전이라 **소개 랜딩**이 먼저 보인다 → "가계부 만들기"
2. 회원가입(약관 동의 필수) → 개인 가계부가 자동으로 생기고 대시보드로 이동
3. 사이드바(모바일은 상단) 가계부 스위처 → "새 공유 가계부" → 구성원 화면에서 초대 링크 만들기
4. 다른 브라우저(또는 시크릿 창)에서 다른 계정으로 가입 후 초대 링크를 열어 참여 → 거래 등록·정산 확인

#### 자주 막히는 곳

| 증상 | 확인 |
|---|---|
| `JWT_SECRET 환경변수가 설정되지 않았습니다` | `.env` 의 `JWT_SECRET` 이 비어 있음 (2단계) |
| DB 연결 실패 / 타임아웃 | Supabase 무료 프로젝트가 7일 미사용으로 **일시정지** → 대시보드에서 Restore. `DB_URL` 이 Session pooler(5432) 인지 확인 |
| `Port 8080 was already in use` | 이미 떠 있는 백엔드를 끄거나 `.env` 에 `SERVER_PORT=다른 포트` (프론트 프록시 대상도 `frontend/vite.config.ts` 에서 함께 변경) |
| 화면은 뜨는데 로그인·가입이 실패 | 백엔드가 실행 중인지(3단계), 브라우저 개발자 도구 Network 탭에서 `/api` 요청 응답 확인 |
| 비밀번호 재설정 메일이 안 옴 | 개발 중에는 정상 — 백엔드 터미널 로그의 `reset-password#token=` 링크를 연다 |

#### 테스트

```bash
cd backend && ./gradlew test                  # 외부 DB 없이 실행 (embedded PostgreSQL 17)
cd frontend && npm run lint && npm run build
node e2e/run.mjs                              # 프로젝트 루트에서, 백엔드·프론트 실행 중일 때 (운영 DB 대상 금지)
```

### 문서

- [요구사항·정책 결정 사항](docs/REQUIREMENTS.md)
- [DB 상세 설계](docs/DATABASE.md) · [ERD](docs/ERD.md)
- [API 설계](docs/API.md)
- [아키텍처·개발 환경·구현 계획](docs/DEVELOPMENT.md)
- [배포 가이드](docs/DEPLOYMENT.md) · [배포 전 직접 할 일](docs/DEPLOY-CHECKLIST.md) · 설정 예시 [deploy/](deploy)
