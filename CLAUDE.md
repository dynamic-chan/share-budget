# CLAUDE.md — 같이가(Shared Ledger) 개발 규칙

개인 가계부 + 여러 공유 가계부를 통합 관리하는 반응형 웹 서비스. 서비스 이름은 **같이가**(D-39), Shared Ledger 는 내부 코드명 — 패키지·서버 경로·저장소 키 `shared-ledger:*`·토큰 발급자는 바꾸지 않는다.
상세 문서: `docs/REQUIREMENTS.md`(정책·결정 사항 D-xx), `docs/DATABASE.md`, `docs/ERD.md`, `docs/API.md`, `docs/DEVELOPMENT.md`, `docs/DEPLOYMENT.md`(배포·운영).

## 스택
- backend/: Java 21(Gradle toolchain), Spring Boot 3.5.x, Security, Data JPA, Validation, Flyway, springdoc, Lombok — 패키지 `com.sharedledger`
- frontend/: React 19, TypeScript 5.9, Vite 7, React Router 7, TanStack Query 5, Zustand 5, Axios, Tailwind 4
- DB: **PostgreSQL 17 (Supabase), 스키마 `ledger`** (원본 기획의 MySQL에서 변경 — D-00)
- 마이그레이션: `database/migration/V{n}__{desc}.sql` 이 원본. Gradle이 빌드 시 `classpath:db/migration`으로 복사. 적용된 마이그레이션은 절대 수정하지 않고 새 버전을 추가
- 이 PC에서는 Docker 사용 불가. 테스트는 Zonky embedded PostgreSQL 사용

## 명령어
- Backend: `cd backend && ./gradlew build` / `./gradlew test` / `./gradlew bootRun` (루트 `.env` 자동 로드)
- Frontend: `cd frontend && npm run dev` / `npm run build` / `npm run lint`
- E2E 통합 점검 (서버 실행 중, 루트에서): `node e2e/run.mjs` — 기능 시나리오·보안 매트릭스·화면 점검. 운영 DB 대상 실행 금지
- 기능 구현 후 반드시 빌드·테스트 실행. 실패 시 원인 분석 → 수정 → 재검증

## Git·버전 (docs/DEVELOPMENT.md §3-1)
- `main` = 운영 상태. **main 에 직접 커밋·푸시 금지.** 작업은 `feature/` `fix/` `docs/` `chore/` 브랜치에서
- 검증 통과 → PR → squash merge → 배포할 커밋에 주석 태그 `vX.Y.Z`(단계 진행 중이면 `-beta.N`) → 태그 기준 배포
- 커밋·푸시·태그·배포는 사용자 확인 후. **PR 합치기는 사용자가 직접 한다**(Claude 는 PR 까지 만들고 합쳐 달라고 요청, 합쳐진 뒤 main 을 받아 태그·배포)
- 새 마이그레이션이 있으면 배포 전 DB 백업(DEPLOYMENT §7.1)

## 핵심 비즈니스 정책 (위반 금지)
1. 회원가입 시 개인 가계부(PERSONAL) 자동 생성. 사용자당 1개. 개인 가계부에 다른 사용자 추가 불가
2. 공유 가계부(SHARED) 생성자 = 최초 ADMIN. 권한은 ADMIN / MEMBER, 가계부별 독립. 마지막 ADMIN은 나가기·강등 불가
3. 거래는 `type`(INCOME/EXPENSE)과 `visibility`(PRIVATE/BOOK)를 별도로 가진다
4. **PRIVATE 거래는 작성자 외 누구에게도 노출 금지** — 목록·상세·통계·예산·정산·대시보드·검색 전부. 서버 쿼리에서 `(visibility='BOOK' OR author_id=:me)` 적용. 프론트 숨김으로 대체 금지
5. 권한 없는 가계부·타인 PRIVATE 거래 접근은 404 (존재 여부 비노출)
6. 작성자(author) ≠ 결제자(payer) 가능. 부담액은 `transaction_shares`, 합계 = 거래 금액(원 단위 분할, 나머지는 결제자)
7. 정산 잔액 = 실제 결제 금액 − 최종 부담 금액 (양수=받을 돈). 탐욕적 상계로 송금 최소화. 정산은 BOOK 공개 EXPENSE만 대상
8. 정산(REQUESTED/COMPLETED)에 포함된 거래는 수정·삭제 잠금. 정산 시점 데이터는 스냅샷 보존, 취소·재계산 이력 보존
9. 대시보드에서 서로 다른 가계부 금액을 합산해 하나의 잔액처럼 표시 금지
10. 확정된 결정 사항(REQUIREMENTS §5 D-xx, 2026-11-09 확정)은 사용자 확인 없이 변경·확장 금지. 정책 충돌 시 대안 제시
11. taste-skill(`design-taste-frontend`)은 랜딩 페이지용. 앱 화면 디자인(docs/DEVELOPMENT.md §1.3, D-25)과 소개 랜딩(`frontend/public/landing`, §1.4, D-30) 모두 완료. 랜딩의 `assets/` 키트 파일은 수정 금지, 화면 속 예시 금액은 정책대로 계산된 값 유지

## 코딩 규칙
- 작업 전 현재 구조 확인, 구현 전 계획 제시. 기존 파일 임의 삭제·덮어쓰기 금지
- Controller → Service → Repository 분리. 비즈니스 로직·권한 검증·`@Transactional`은 Service
- 가계부 접근 검증은 `BookAccessService` 단일 진입점 사용 (`requireMember`/`requireAdmin`, 구성원·권한을 바꾸는 작업은 `lockAndRequire*` 로 가계부 행 잠금). 개인 가계부 제한은 `BookAccessService.requireShared`
- Entity 직접 반환 금지. Request/Response DTO 분리(Java record)
- 응답은 `ApiResponse<T>` 형식 통일, 예외는 `BusinessException(ErrorCode)` + `GlobalExceptionHandler`
- 통계·예산·대시보드 집계는 `StatisticsRepository` 의 SCOPE 조건(공유=BOOK 만, 개인=본인)만 사용. 정산 계산은 `SettlementCalculator`(순수 로직), 정산 대상 잠금은 `findSettleableForUpdate`
- 금액은 `BigDecimal`(DB `NUMERIC(15,2)`), `double`/`float` 금지. 비교는 `compareTo`. 입력 검증은 `MoneyUtils.requireWon`, 부담액은 `ShareCalculator`(순수 로직)
- 거래 조회는 반드시 `TransactionSpecs.visibleIn` 또는 `TransactionRepository.findVisible`/`dailySums` 처럼 가시성 조건이 들어간 쿼리만 사용
- 여러 행이 함께 바뀌는 로직(정산, 거래+부담액)은 하나의 트랜잭션. 거래·정산은 낙관적 락(`@Version`)
- 조회는 소프트 삭제 조건(`deleted_at IS NULL`) 필수
- Entity: `domain/{도메인}/entity`, protected 기본 생성자 + 정적 팩터리, setter 금지, 다른 애그리거트는 `@ManyToOne(LAZY)` (규칙 상세: docs/DATABASE.md §7)
- 스키마 변경은 새 Flyway 마이그레이션 추가 + `database/schema.sql` 스냅샷·docs/DATABASE.md 갱신. 엔티티는 `ddl-auto=validate` 로 검증됨
- 문자열 연결 SQL 금지(JPQL/Criteria/파라미터 바인딩만)
- 비밀값(JWT, DB 비밀번호) 하드코딩 금지 — 환경변수/`.env`
- 비밀번호 BCrypt, Refresh Token은 SHA-256 해시로 저장
- 로그인 무차별 대입 방어(D-29): 계정 잠금은 `LoginAttemptService`, IP 제한은 `AuthRateLimitFilter`. 429 는 `TooManyRequestsException`(Retry-After). 새 인증 API 를 추가하면 IP 제한 규칙도 추가
- 간편 로그인(D-37·D-38): 계정 식별은 `user_social_accounts`(제공자+회원번호)만, 이메일로 자동 합치기 금지. 흐름은 `OAuthService`(state+PKCE, 서명 쿠키 `OAuthFlowTokens`), 새 제공자는 `OAuthClient` 구현 + `OAuthProvider` 추가(IP 제한 규칙은 자동). 제공자 토큰 저장·주소에 토큰 싣기 금지. `users.email`·`password_hash` 는 NULL 일 수 있다(`User.hasPassword()`)
- 메일은 `MailService`(표준 SMTP)로만 보낸다. 비밀값이 든 메일(재설정 링크)은 커밋 후 비동기(`@TransactionalEventListener` + `@Async`)로 보내 응답 시간에 가입 여부가 드러나지 않게 한다 (D-31)
- 설치형 웹앱(D-33): 서비스 워커 `public/sw.js` 는 캐시·fetch 핸들러를 두지 않는다(가계부 데이터를 기기에 남기지 않음). 앱 이름·아이콘을 바꾸면 `manifest.webmanifest`·`public/icons/`·`favicon.svg`(앱·랜딩)·`index.html` 메타를 함께. 아이콘은 `branding/make_icons.py` 로 원본에서 다시 만든다
- 약관·개인정보처리방침 내용을 바꾸면 `legalContent.ts` 의 `LEGAL_VERSION` 과 백엔드 `LegalTerms.CURRENT_VERSION` 을 함께 올린다 (D-32)
- 인증 주체는 컨트롤러에서 `@CurrentUser AuthUser me` 로 받는다. 탈퇴 사용자 차단은 `UserReader.getActiveUser()` 사용
- 현재 시각은 `Clock` 빈으로 주입(`Instant.now()` 직접 호출 금지) — 테스트는 `MutableClock` 으로 시간 이동
- 프론트: `/books/:bookId/*` 화면은 `BookScope` 가 서버 권한 확인 후 렌더링, 하위 화면은 `useScopedBook()` 으로 가계부를 받는다. 쿼리 키는 `lib/queryKeys.ts`
- 프론트: 인증 상태 `authStore.status`(unknown/authenticated/anonymous), 세션 반영·정리는 `api/session.ts` 의 `applySession`/`clearSession` 만 사용
- 주요 비즈니스 로직(분할, 정산, 권한, 가시성)은 테스트 필수
- Frontend 디자인: 색은 토큰만 사용(하드코딩 금지). 포인트 색은 역할별 — 채움 `bg-accent text-on-accent`, 글자 `text-accent-strong`, 선택 배경 `bg-accent-soft`. 보라 금지. 금액은 `<Amount>`(Manrope). 카테고리 색은 `categoryColor()`. 라이트·다크 둘 다 확인
- Frontend: `<a>` 안에 `<button>` 금지 → `ButtonLink` 사용. 거래 변경 후 `useInvalidateTransactions`
- Frontend: 서버 상태 TanStack Query, 클라이언트 상태 Zustand, API 호출은 `src/api`에서만. 로딩·빈·오류 상태 화면 필수. 모바일 우선
- 기능 완료 시 `docs/API.md` 상태 표시와 관련 문서 갱신

## STEP 보고 형식
구현한 기능 / 생성·수정 파일 / DB 변경 / 실행·테스트 결과 / 문제와 해결 / 다음 단계
