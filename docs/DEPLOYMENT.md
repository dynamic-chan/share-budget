# DEPLOYMENT — 배포 가이드

운영 배포 절차와 운영 환경 설정. 설정 예시 파일은 [`deploy/`](../deploy) 에 있다.

> 검증 범위: 아래 §6 의 운영 프로필 동작은 실제 운영 jar 를 `prod` 프로필로 실행해 확인했다(2026-11-10).
> Nginx·systemd 설정은 표준 구성 예시이며 이 저장소에서 실제 서버에 적용해 보지는 않았다 — 첫 배포 때 §5 점검표로 확인한다.

## 0. 시범 운영 구성 (2026-11-10 결정): Oracle Cloud 무료 VM + DuckDNS + Gmail

지인과 함께 써 보는 단계의 무료 구성. 아래 순서대로 준비한 뒤 §4~§5 의 빌드·배포 절차를 그대로 따른다.

| 구성 요소 | 선택 | 비용 |
|---|---|---|
| 서버 | Oracle Cloud Always Free — Ampere A1(ARM) VM, Ubuntu 24.04 | 무료 |
| 도메인 | DuckDNS 하위 도메인 (`이름.duckdns.org`) | 무료 |
| HTTPS | Let's Encrypt (certbot, 90일마다 자동 갱신) | 무료 |
| DB | Supabase 운영 프로젝트 — 서울 리전 (§3) | 무료 플랜 가능(7일 미사용 시 일시정지·백업 없음) |
| 메일 | Gmail SMTP + 앱 비밀번호 (하루 약 500통) | 무료 |

### 0.1 Oracle Cloud VM
1. 가입 시 고르는 **홈 리전은 나중에 바꿀 수 없다** — 서울(ap-seoul-1) 또는 춘천(ap-chuncheon-1)
2. Compute → Instance 생성: 이미지 **Ubuntu 24.04**, 모양 **VM.Standard.A1.Flex** (1~2 OCPU, 6~12GB 로 충분). "Out of capacity" 가 나오면 다른 가용 도메인이나 시간대에 다시 시도
3. 공인 IP 는 **예약(Reserved) IP** 로 붙인다 — 인스턴스를 다시 만들어도 DuckDNS 주소가 그대로 유지된다
4. 네트워크: VCN → Security List 에 TCP 80, 443 인바운드 허용 (22 는 기본 허용)
5. **OS 방화벽도 열어야 한다** — Oracle 의 Ubuntu 이미지는 iptables 로 22 외 포트를 막아 둔다:
   ```bash
   sudo iptables -I INPUT 6 -m state --state NEW -p tcp --dport 80 -j ACCEPT
   sudo iptables -I INPUT 6 -m state --state NEW -p tcp --dport 443 -j ACCEPT
   sudo netfilter-persistent save
   ```
6. Java 21 (ARM 용 패키지가 apt 에 있다): `sudo apt install -y openjdk-21-jre-headless nginx certbot python3-certbot-nginx`

### 0.2 DuckDNS 도메인
1. https://www.duckdns.org 에 로그인 → 하위 도메인 생성(예: `shared-ledger`) → current ip 에 VM 의 예약 IP 입력
2. `nslookup shared-ledger.duckdns.org` 로 IP 확인 후 §5.3 의 `certbot --nginx -d shared-ledger.duckdns.org`
3. 이후 §5.4 점검표의 `ledger.example.com` 은 이 주소로 읽는다. `deploy/nginx.conf` 의 `server_name`, `backend.env` 의 `CORS_ALLOWED_ORIGINS`·`APP_PUBLIC_URL` 도 같은 주소로

### 0.3 Gmail 메일
1. 보내는 용도의 Gmail 계정에서 2단계 인증을 켠다
2. https://myaccount.google.com/apppasswords 에서 앱 비밀번호(16자리)를 만든다
3. `backend.env` 에 `MAIL_HOST=smtp.gmail.com`, `MAIL_USERNAME`, `MAIL_PASSWORD` 입력 (`deploy/backend.env.example`)
4. 배포 후 비밀번호 재설정을 한 번 요청해 메일이 오는지, 스팸함에 들어가지 않는지 확인

### 0.4 공개 전에 채울 것
- [ ] `frontend/src/pages/legal/legalContent.ts` 의 `OPERATOR`(개인정보 보호책임자 이름·문의 이메일) — 비어 있으면 처리방침에 예시 값이 보인다
- [ ] 같은 파일 §5 의 저장 위치를 실제 리전으로 (Supabase·Oracle 리전)
- [ ] 랜딩 `<link rel="canonical">`·`og:url` (D-30)

## 1. 운영 구성 (권장)

```
            HTTPS (443)
사용자 ──▶ Nginx ─┬─ /            → 프론트 정적 파일 (frontend/dist)
                 └─ /api/*       → 127.0.0.1:8080  Spring Boot (java -jar, systemd)
                                         │ JDBC (TLS, Session pooler)
                                         ▼
                                  Supabase PostgreSQL 17 (서울 리전, 스키마 ledger)
```

- 서버 1대(예: 2 vCPU / 2GB RAM)로 충분한 규모를 기준으로 한다. Docker 없이 jar + Nginx + systemd 로 운영한다.
- **프론트와 API 를 같은 도메인**으로 서비스한다 (§2 이유).
- 백엔드는 루프백(127.0.0.1)에만 열고 Nginx 만 외부에 노출한다.

## 2. 꼭 알아야 할 제약: 같은 도메인

Refresh Token 쿠키는 `HttpOnly; Secure; SameSite=Strict; Path=/api/v1/auth` 다 (D-20).

| 배포 형태 | 동작 |
|---|---|
| `ledger.example.com` 하나에서 `/` 프론트 + `/api` 프록시 (**권장**) | ✅ 그대로 동작 |
| `app.example.com` (프론트) + `api.example.com` (API) — 같은 상위 도메인 | ✅ 같은 사이트라 쿠키 전송됨. 백엔드 `CORS_ALLOWED_ORIGINS=https://app.example.com`, 프론트 빌드 시 `VITE_API_BASE_URL=https://api.example.com/api/v1` |
| `xxx.vercel.app` + `yyy.onrender.com` 처럼 **서로 다른 사이트** | ❌ SameSite=Strict 쿠키가 전송되지 않아 새로고침하면 로그아웃된다 |

PaaS 를 쓰더라도 **같은 상위 도메인의 커스텀 도메인**을 연결한다. 쿠키 정책을 SameSite=None 으로 완화하는 것은 CSRF 방어가 약해지므로 별도 검토 없이 하지 않는다.

## 3. Supabase 운영 프로젝트

개발용 프로젝트(싱가포르 리전, 무료)와 **분리**한다.

| 항목 | 설정 |
|---|---|
| 리전 | Northeast Asia (Seoul) — 프로젝트 생성 시에만 선택 가능 |
| 플랜 | Pro 이상 권장 — 무료 플랜은 7일 미사용 시 일시정지, 자동 백업 없음 |
| Data API | **비활성화** (Project Settings → Data API). 이 서비스는 Spring 백엔드만 DB 에 접근한다 (D-22) |
| 접속 | Connect → **Session pooler** (5432). Transaction pooler(6543)는 쓰지 않는다 |
| 비밀번호 | 새로 생성한 강한 비밀번호. 개발 DB 비밀번호 재사용 금지 |
| 네트워크 | Database → Network restrictions 에서 백엔드 서버 IP 만 허용 |
| 연결 수 | `DB_POOL_SIZE` 는 pooler 허용 연결 수보다 작게 (기본 5) |
| 백업 | Pro 플랜 일일 백업 + 배포 전 수동 덤프 (§7) |

스키마·테이블은 백엔드가 처음 기동할 때 Flyway 가 만든다 (`ledger` 스키마, V1~). 직접 SQL 을 실행하지 않는다.

## 4. 빌드

```bash
# 백엔드 (JDK 21 필요. 테스트 포함)
cd backend
./gradlew clean build          # 테스트 → build/libs/shared-ledger-backend-<version>.jar (실행 가능한 jar 1개)

# 프론트
cd frontend
npm ci
npm run build                  # → dist/  (같은 도메인 배포면 VITE_API_BASE_URL 지정 불필요, 기본 /api/v1)
```

- jar 에는 Flyway 마이그레이션(`database/migration`)이 포함된다.
- 운영 서버에는 **Java 21 런타임**이 필요하다 (`java -version` 으로 확인).

## 5. 첫 배포

### 5.1 서버 준비 (Ubuntu 예)

```bash
sudo apt install -y openjdk-21-jre-headless nginx certbot python3-certbot-nginx
sudo useradd --system --home /opt/shared-ledger --shell /usr/sbin/nologin ledger
sudo mkdir -p /opt/shared-ledger /etc/shared-ledger /var/www/shared-ledger
```

### 5.2 백엔드

```bash
# 1) 환경변수 (비밀값은 이 파일에만)
sudo cp deploy/backend.env.example /etc/shared-ledger/backend.env
sudo chmod 600 /etc/shared-ledger/backend.env      # 값 입력: DB 접속 정보, 새 JWT_SECRET(openssl rand -base64 48), 도메인
# 2) jar
sudo cp backend/build/libs/shared-ledger-backend-*.jar /opt/shared-ledger/app.jar
sudo chown -R ledger:ledger /opt/shared-ledger
# 3) 서비스
sudo cp deploy/shared-ledger.service /etc/systemd/system/
sudo systemctl daemon-reload && sudo systemctl enable --now shared-ledger
journalctl -u shared-ledger -f        # "Started SharedLedgerApplication" 확인
curl -s http://127.0.0.1:8080/actuator/health    # {"status":"UP"}
```

### 5.3 프론트 + Nginx

```bash
sudo cp -r frontend/dist/* /var/www/shared-ledger/
sudo cp deploy/nginx.conf /etc/nginx/conf.d/shared-ledger.conf   # 도메인 수정
sudo certbot --nginx -d ledger.example.com                        # HTTPS 인증서
sudo nginx -t && sudo systemctl reload nginx
```

### 5.4 배포 후 점검표

| 확인 | 방법 | 기대 |
|---|---|---|
| HTTPS | 브라우저로 `https://ledger.example.com` | 로그인 화면, 인증서 정상 |
| API | `curl https://ledger.example.com/api/v1/system/ping` | `"status":"ok"` |
| Swagger 차단 | `curl -o /dev/null -w '%{http_code}' .../swagger-ui.html` | 404 |
| actuator 외부 차단 | `.../actuator/health` | 404 (서버 안에서만 확인) |
| 백엔드 외부 노출 없음 | 외부에서 `http://<서버IP>:8080` | 접속 불가 |
| 로그인 유지 | 로그인 → 새로고침 | 로그인 유지 (Refresh 쿠키 동작) |
| SPA 경로 | `https://…/books/1/calendar` 직접 접속 | 화면 표시 (404 아님) |
| 소개 랜딩 | 로그아웃 상태로 `https://ledger.example.com/` | `/landing/index.html` 로 이동 (정적 파일, `frontend/dist/landing/`) |
| 비밀번호 재설정 메일 | 로그인 화면 → 비밀번호를 잊으셨나요? → 내 이메일 | 메일 도착, 링크가 `https://…/reset-password#token=` 로 열림 |
| 약관 화면 | `https://…/terms`, `/privacy` | 운영자·연락처가 실제 값 |

E2E 점검(`node e2e/run.mjs`)은 테스트 계정을 만들므로 **운영에 돌리지 않는다.** 스테이징이 있다면 `E2E_BASE_URL=https://staging… node e2e/run.mjs`.

## 6. 운영 프로필(`prod`)이 하는 일 — 검증 결과

`SPRING_PROFILES_ACTIVE=prod` 로 실행한 운영 jar 에서 확인 (2026-11-10):

| 항목 | 결과 |
|---|---|
| 필수 비밀값 누락 | `JWT_SECRET` 이 없으면 "JWT_SECRET 환경변수가 설정되지 않았습니다"로 **기동 실패** (잘못된 값으로 뜨지 않음). `MAIL_HOST` 가 없어도 기동 실패 (재설정 링크가 로그에 남지 않게, D-31) |
| Flyway | 기존 스키마면 "Schema ledger is up to date", 새 DB 면 V1~ 적용 |
| Swagger / OpenAPI | `/swagger-ui.html`, `/v3/api-docs` 404 |
| 헬스체크 | `/actuator/health` → `{"status":"UP"}` (상세 정보 비노출) |
| CORS | 허용 도메인 200, 그 외 403 |
| 오류 응답 | 스택트레이스·내부 메시지 없이 `{success:false, error:{code,message}}` |
| 실제 클라이언트 IP | Tomcat RemoteIpValve(`forward-headers-strategy: native`) — **신뢰 프록시(루프백·사설망)를 거친 요청만** `X-Forwarded-For` 를 인정하고 오른쪽부터 읽는다. 클라이언트가 헤더 맨 앞 값을 매번 바꿔도 같은 IP 로 집계되어 로그인 IP 제한(D-29)을 우회할 수 없음을 확인 |
| 종료 | graceful shutdown (진행 중 요청 최대 20초 대기) |

## 7. 업데이트 배포와 롤백

```bash
# 0) 로컬: 테스트 통과 확인 (./gradlew clean build, npm run lint && npm run build)
# 1) 새 마이그레이션이 있으면 DB 백업 먼저 (§7.1)
# 2) 백엔드: jar 교체 → 재시작 (기동 시 Flyway 가 새 마이그레이션 적용)
sudo cp /opt/shared-ledger/app.jar /opt/shared-ledger/app.jar.prev
sudo cp backend/build/libs/shared-ledger-backend-*.jar /opt/shared-ledger/app.jar
sudo systemctl restart shared-ledger && curl -s http://127.0.0.1:8080/actuator/health
# 3) 프론트: dist 교체 (index.html 은 캐시하지 않으므로 즉시 반영)
sudo rsync -a --delete frontend/dist/ /var/www/shared-ledger/
```

**롤백**
- 백엔드: `app.jar.prev` 로 되돌리고 재시작. 단, **이미 적용된 마이그레이션은 되돌려지지 않는다** — 마이그레이션은 항상 이전 버전 코드와도 호환되게(컬럼 추가는 nullable 로, 삭제는 다음 배포에서) 작성한다. 호환되지 않는 변경이면 §7.1 백업으로 복구한다.
- 프론트: 이전 `dist` 를 다시 복사.

### 7.1 DB 백업·복구

```bash
# 백업 (ledger 스키마만, 운영 접속 정보 사용)
pg_dump "postgresql://postgres.<ref>:<비밀번호>@<pooler-host>:5432/postgres?sslmode=require" \
  --schema=ledger --no-owner --format=custom --file=ledger-$(date +%Y%m%d-%H%M).dump
# 복구 (새 프로젝트 또는 비운 스키마에)
pg_restore --no-owner --dbname="<접속 문자열>" ledger-YYYYMMDD-HHMM.dump
```

Supabase Pro 플랜은 일일 자동 백업을 제공한다 (대시보드 → Database → Backups). 수동 덤프는 배포 직전 안전장치다.

## 8. 운영 체크리스트

- [ ] HTTPS 만 허용 (HTTP → HTTPS 리다이렉트, HSTS) — Refresh 쿠키는 `Secure`
- [ ] 백엔드는 `SERVER_ADDRESS=127.0.0.1`, 방화벽에서 8080 외부 차단
- [ ] `/etc/shared-ledger/backend.env` 권한 600, 저장소에 커밋하지 않음
- [ ] 운영용 `JWT_SECRET`·DB 비밀번호를 새로 생성 (개발 값 재사용 금지)
- [ ] Supabase Data API 비활성화, 네트워크 제한, Pro 플랜 백업
- [ ] 로그인 무차별 대입 방어(D-29)는 **서버 메모리** 기준 — 백엔드를 여러 대로 늘리면 Redis 등으로 이전 필요
- [ ] `JWT_SECRET` 을 바꾸면 발급된 Access Token(30분)이 모두 무효가 된다. Refresh Token 은 DB 기반이라 영향 없음 → 사용자는 자동 재발급으로 계속 사용
- [ ] 모니터링: `/actuator/health` 를 서버 안에서 주기 확인, `journalctl -u shared-ledger` 로그

## 9. 아직 하지 않은 것 (필요 시)

- 컨테이너(Docker) 이미지 — 이 개발 PC 에서 Docker 를 쓸 수 없어 만들지 않았다
- CI/CD 파이프라인 (빌드·테스트·배포 자동화)
- Content-Security-Policy 헤더 — `index.html` 의 테마 인라인 스크립트 해시와 외부 폰트(Google Fonts, jsDelivr) 허용 목록을 함께 정해야 한다
- 영수증 첨부용 Supabase Storage (D-14, MVP 이후)
- 랜딩 페이지 `<link rel="canonical">` 와 `og:url` — 운영 도메인 확정 후 `frontend/public/landing/index.html` 에 추가 (D-30)
