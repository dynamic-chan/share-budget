# DEPLOYMENT — 배포 가이드

운영 배포 절차와 운영 환경 설정. 설정 예시 파일은 [`deploy/`](../deploy) 에 있다.

> 검증 범위: 아래 §6 의 운영 프로필 동작은 실제 운영 jar 를 `prod` 프로필로 실행해 확인했다(2026-11-10).
> Nginx·systemd 설정은 표준 구성 예시이며 이 저장소에서 실제 서버에 적용해 보지는 않았다 — 첫 배포 때 §5 점검표로 확인한다.

## 0. 시범 운영 구성 (2026-11-10 결정): Oracle Cloud 무료 VM + DuckDNS + Gmail

지인과 함께 써 보는 단계의 무료 구성. 아래 순서대로 준비한 뒤 §4~§5 의 빌드·배포 절차를 그대로 따른다.
Oracle 가입 전에 AWS 에서 먼저 써 보려면 §0.1 대신 [§0.5](#05-대안-aws-ec2-로-먼저-해-보기).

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
2. `nslookup shared-ledger.duckdns.org` 로 IP 확인 후 인증서 발급 — 우리 nginx 설정을 넣기 **전에** 기본 사이트(/var/www/html)로 받는다:
   ```bash
   sudo certbot certonly --webroot -w /var/www/html -d shared-ledger.duckdns.org --register-unsafely-without-email --agree-tos -n
   # 갱신 뒤 nginx 가 새 인증서를 읽도록 (webroot 방식은 자동 reload 하지 않는다)
   printf '#!/bin/sh\nsystemctl reload nginx\n' | sudo tee /etc/letsencrypt/renewal-hooks/deploy/reload-nginx.sh
   sudo chmod 755 /etc/letsencrypt/renewal-hooks/deploy/reload-nginx.sh
   ```
   이후 §5.3 에서 `deploy/nginx.conf` 를 넣고 `sudo rm /etc/nginx/sites-enabled/default`, `sudo certbot renew --dry-run` 으로 갱신 확인 (80 포트의 `/.well-known/acme-challenge/` 예외가 갱신 경로)
3. 이후 §5.4 점검표의 `ledger.example.com` 은 이 주소로 읽는다. `deploy/nginx.conf` 의 `server_name`, `backend.env` 의 `CORS_ALLOWED_ORIGINS`·`APP_PUBLIC_URL` 도 같은 주소로

### 0.3 Gmail 메일
1. 보내는 용도의 Gmail 계정에서 2단계 인증을 켠다
2. https://myaccount.google.com/apppasswords 에서 앱 비밀번호(16자리)를 만든다
3. `backend.env` 에 `MAIL_HOST=smtp.gmail.com`, `MAIL_USERNAME`, `MAIL_PASSWORD` 입력 (`deploy/backend.env.example`)
4. 배포 후 비밀번호 재설정을 한 번 요청해 메일이 오는지, 스팸함에 들어가지 않는지 확인
   - `MAIL_PASSWORD` 는 **앱 비밀번호(16자리)** 다. Gmail 로그인 비밀번호를 넣으면 `535 Username and Password not accepted` 로 실패한다 (화면은 D-31 에 따라 항상 같은 안내라 서버 로그에서만 보인다: `journalctl -u shared-ledger | grep 메일`)
   - 처음엔 스팸함으로 갈 수 있다 — 링크 도메인(`duckdns.org`)의 평판과 새 발신 계정 때문. 시범 단계에선 받는 사람이 "스팸 아님"·연락처 추가. 근본 해결은 자체 도메인 + 발송 서비스(Resend·Brevo 등, SPF/DKIM/DMARC)로 `MAIL_*` 교체 (코드 변경 없음, 처리방침 위탁 업체·버전 갱신)

### 0.4 공개 전에 채울 것
- [x] `frontend/src/pages/legal/legalContent.ts` 의 `OPERATOR`(개인정보 보호책임자 이름·문의 이메일) — 비어 있으면 처리방침에 예시 값이 보인다
- [x] 같은 파일 §5 의 저장 위치를 실제 리전으로 (Supabase·Oracle 리전) — 현재 호주(시드니)
- [x] 서버를 AWS 로 띄웠다면(§0.5) 같은 파일 §5 의 `Oracle Corporation(미국) — 서버 운영` 을 `Amazon Web Services, Inc.(미국) — 서버 운영` 으로 바꾼다. 나중에 Oracle 로 옮기면 다시 바꾸고, 처리방침이 바뀔 때마다 `LEGAL_VERSION`·`LegalTerms.CURRENT_VERSION` 을 함께 올린다 (D-32)
- [x] 랜딩 `<link rel="canonical">`·`og:url` (D-30) — 도메인을 바꾸면 함께 바꾼다

### 0.5 대안: AWS EC2 로 먼저 해 보기

> **현재 운영 (2026-11-11 첫 배포)**: AWS EC2 t3.small(Ubuntu 24.04, 시드니) + 탄력적 IP + `https://dynamic-share.duckdns.org` + Supabase `shared-ledger-prd`(시드니) + Gmail SMTP. §5.4 점검표·비밀번호 재설정 메일까지 실제 확인.

Oracle 가입 전에 AWS 에서 먼저 써 보는 경우. **§0.2(DuckDNS)·§0.3(Gmail)·§3(Supabase)·§4~§5(빌드·배포)는 그대로**이고, 서버를 만드는 부분만 아래로 바꾼다.
나중에 Oracle 로 옮길 때는 새 서버에 §5 를 다시 하고 DuckDNS 의 IP 를 바꾼다. AWS 무료 플랜은 리전이 시드니로 고정되므로(아래 3번) DB 도 시드니에 두고, 옮길 때 서울로 한 번 이전한다.

**요금 (2025-07 이후 신규 계정 기준 — 가입 화면에서 다시 확인)**
- 예전의 "t2.micro 12개월 무료" 가 아니라 **크레딧 방식**: 가입 시 $100, 안내된 활동을 마치면 최대 $100 추가
- **무료(Free) 플랜**: 6개월이 지나거나 크레딧을 다 쓰면 끝나고, 계속 쓰려면 유료 플랜으로 바꿔야 한다. 그 전까지 요금이 청구되지 않아 맛보기에 가장 안전하다
- 서버(t4g.small) + 디스크 20GB + 공인 IPv4 를 합쳐 대략 월 $15~20 가 크레딧에서 빠진다 (서울 리전 콘솔에서 확인)
- 오래 무료로 운영할 계획이면 결국 Oracle(§0.1)이 유리하다 — 기간 제한이 없고 메모리가 더 크다

**절차**
1. 가입 시 **Free 플랜** 선택 → 루트 계정에 MFA 설정
2. 남은 크레딧은 콘솔 홈의 무료 플랜 위젯에서 확인한다 (무료 플랜은 청구가 없어 예산 알림 대신 가끔 확인으로 충분)
3. **리전은 시드니(ap-southeast-2)로 고정된다** — "새로운 AWS 경험" 무료 플랜은 가입 국가에 따라 리전 1개(한국은 시드니)만 쓸 수 있다. 서울로 바꾸려면 "고급 기능 활성화"가 필요한데, 유료 플랜 업그레이드가 먼저이고 되돌릴 수 없으며 지출 한도가 사라지므로 **하지 않는다** (2026-11-11 확인)
   - 서버가 시드니이므로 **운영 Supabase 도 Oceania (Sydney) 리전**에 만든다. 서울 DB 와는 질의마다 왕복 약 140ms 가 더해져 화면이 느려진다
   - 처리방침 §5 의 저장 위치는 "호주(시드니)" 로 적는다
   - 나중에 Oracle(서울·춘천)로 옮길 때는 서울 Supabase 를 새로 만들고 §7.1 의 덤프·복구로 데이터를 옮긴다
4. EC2 → 인스턴스 시작
   - 이미지: **Ubuntu Server 24.04 LTS** — 아키텍처는 고를 인스턴스 유형에 맞춘다 (t4g = 64비트 Arm, t3 = x86)
   - 인스턴스 유형: **t4g.small**(Arm, 2GB) 또는 **t3.small**(x86, 2GB). 콘솔에 "프리 티어 사용 가능" 표시가 있는 것 중에서 고른다. 1GB(t3.micro·t4g.micro)는 Spring Boot 에 빠듯하므로 고른다면 아래 7번의 swap 이 필수
   - 키 페어: 새로 만들고 `.pem` 을 내려받아 안전한 곳에 보관 (다시 받을 수 없다)
   - 네트워크(보안 그룹): **SSH 22 — 내 IP 만**, **HTTP 80·HTTPS 443 — 모든 곳(0.0.0.0/0)**. 8080 은 열지 않는다
   - 스토리지: gp3 20GB
5. EC2 → 네트워크 및 보안 → **탄력적 IP(Elastic IP)** 할당 → 인스턴스에 연결. 이 주소를 DuckDNS(§0.2)와 Supabase 네트워크 제한(§3)에 쓴다
   - 무료 플랜 콘솔에서 보안 자격 증명·리전 변경 등 일부 화면은 "고급 기능 활성화" 를 요구한다. 누르지 말고 건너뛴다
   - ⚠ 인스턴스에 연결하지 않은 탄력적 IP 도 요금이 나간다. 인스턴스를 지우면 탄력적 IP 도 **릴리스**한다
6. 이 PC(Windows)에서 접속:
   ```powershell
   icacls .\shared-ledger.pem /inheritance:r /grant:r "$($env:USERNAME):(R)"   # 키 파일 권한을 나만 읽기로
   ssh -i .\shared-ledger.pem ubuntu@<탄력적 IP>
   ```
7. 서버 준비 — Oracle 과 달리 **iptables 설정(§0.1 5번)은 필요 없다** (보안 그룹이 방화벽 역할):
   ```bash
   sudo apt update && sudo apt upgrade -y
   # 메모리 여유용 swap 2GB (1GB 인스턴스는 필수, 2GB 도 권장)
   sudo fallocate -l 2G /swapfile && sudo chmod 600 /swapfile
   sudo mkswap /swapfile && sudo swapon /swapfile
   echo '/swapfile none swap sw 0 0' | sudo tee -a /etc/fstab
   ```
   이후 §5.1 부터 그대로 (Java 21·nginx·certbot 은 Arm·x86 모두 apt 로 설치된다)
8. 빌드(§4)는 **이 PC 에서** 하고 결과물만 `scp` 로 올린다 — 작은 서버에서 Gradle 빌드를 돌리면 메모리가 부족하다

**쓰지 않을 것** (크레딧이 빨리 줄거나 무료 플랜에서 막힌다): NAT 게이트웨이, 로드밸런서(ALB), RDS, 연결 안 된 탄력적 IP, 쓰지 않는 EBS 스냅샷

**정리할 때** (Oracle 로 옮긴 뒤): DuckDNS IP 를 새 서버로 바꾸고 동작 확인 → EC2 인스턴스 종료 → 탄력적 IP 릴리스 → 남은 볼륨·스냅샷 삭제 → Supabase 네트워크 제한의 IP 교체

### 0.6 간편 로그인 키 (V2, D-37)
키를 넣지 않은 제공자는 로그인 화면에 버튼이 나오지 않고 API 도 꺼진다 — 키 없이 배포해도 기존 기능에는 영향이 없다.
콜백 주소는 `APP_PUBLIC_URL` + `/api/v1/auth/oauth/{kakao|google}/callback` 이다 (개발: `http://localhost:5173/...`, Vite 프록시를 거친다).

**카카오** — https://developers.kakao.com
1. 내 애플리케이션 → 애플리케이션 추가 (앱 이름 **같이가**, 회사명은 운영자 이름, 아이콘은 `branding/kakao-icon-128.png` — 250KB 미만·128×128 이하 권장)
2. 앱 설정 > 앱 > 일반: 비즈 앱 전환 — **개인 개발자 비즈 앱**(본인인증 + 카카오비즈니스 통합 서비스 약관 동의). 이메일을 필수 동의로 받기 위해 필요
3. 플랫폼 키 > **REST API 키** 상세 (앱 키 구조 개편 후 — 예전 "카카오 로그인 > 보안"·"Redirect URI" 메뉴가 여기로 옮겨졌다)
   - 리다이렉트 URI(로그인) 두 개 등록
     - `https://dynamic-share.duckdns.org/api/v1/auth/oauth/kakao/callback`
     - `http://localhost:5173/api/v1/auth/oauth/kakao/callback`
   - 클라이언트 시크릿(로그인): 코드 생성 + 사용함 (권장)
4. 카카오 로그인: 사용 설정 ON
5. 카카오 로그인 > 동의항목: 닉네임(필수), 카카오계정(이메일)(필수 — 비즈 앱 전환 후 선택 가능)
6. (서버에서 REST API 로만 로그인하므로 JavaScript SDK 용 사이트 도메인 등록은 필요 없다)
7. 키 → `backend.env`: `KAKAO_CLIENT_ID`=REST API 키(3번에서 설정한 그 키), `KAKAO_CLIENT_SECRET`=클라이언트 시크릿, `KAKAO_ADMIN_KEY`=어드민 키(앱 > 어드민 키)(탈퇴·연결 해제 시 카카오 쪽 연결 끊기, 서버에만 둔다)

**구글** — https://console.cloud.google.com
1. 새 프로젝트 → API 및 서비스 > OAuth 동의 화면: 외부, 앱 이름 **같이가**·지원 이메일·개발자 연락처, 범위는 기본(`openid`, `email`, `profile`)만
2. 사용자 인증 정보 > OAuth 클라이언트 ID 만들기: 웹 애플리케이션
   - 승인된 리디렉션 URI: `https://dynamic-share.duckdns.org/api/v1/auth/oauth/google/callback`, `http://localhost:5173/api/v1/auth/oauth/google/callback`
3. 게시 상태가 "테스트"인 동안은 등록한 테스트 사용자만 로그인된다 → 시범 운영 인원을 테스트 사용자로 넣거나 "앱 게시". 기본 범위만 쓰면 민감 범위 심사는 없지만, 홈페이지·개인정보처리방침 주소(`/privacy`)와 도메인 확인을 요구할 수 있다 — duckdns 주소로 막히면 자체 도메인을 산다 (PRD 위험 항목)
4. 키 → `backend.env`: `GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET`

키를 넣거나 바꾼 뒤 `sudo systemctl restart shared-ledger`. 로그인 화면에 버튼이 보이는지, 실제 휴대폰(설치한 앱·카카오톡 인앱 브라우저 포함)에서 로그인 후 앱으로 돌아오는지 확인한다.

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
| 백업 | 운영 서버의 매일 자동 덤프(§7.2, 무료 플랜이라 Supabase 백업 없음) + 배포 전 수동 덤프(§7.1). Pro 로 올리면 Supabase 일일 백업도 |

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
# 인증서는 먼저 받아 둔다 (§0.2 2번: certbot certonly --webroot + reload 훅)
sudo cp -r frontend/dist/. /var/www/shared-ledger/
sudo cp deploy/nginx.conf /etc/nginx/conf.d/shared-ledger.conf   # ledger.example.com → 실제 도메인
sudo rm -f /etc/nginx/sites-enabled/default
sudo nginx -t && sudo systemctl reload nginx
sudo certbot renew --dry-run                                      # 자동 갱신 확인
```

### 5.4 배포 후 점검표

| 확인 | 방법 | 기대 |
|---|---|---|
| HTTPS | 브라우저로 `https://ledger.example.com` | 로그인 화면, 인증서 정상 |
| API | `curl https://ledger.example.com/api/v1/system/ping` | `"status":"ok"` |
| Swagger 차단 | `curl .../swagger-ui.html`, `.../api/v3/api-docs` | 앞은 프론트 index.html(200, Nginx 가 `/api/` 밖은 백엔드로 보내지 않음), 뒤는 401 — Swagger 화면·JSON 이 나오지 않으면 정상 |
| actuator 외부 차단 | `.../actuator/health` | 404 (서버 안에서만 확인) |
| 백엔드 외부 노출 없음 | 외부에서 `http://<서버IP>:8080` | 접속 불가 |
| 로그인 유지 | 로그인 → 새로고침 | 로그인 유지 (Refresh 쿠키 동작) |
| SPA 경로 | `https://…/books/1/calendar` 직접 접속 | 화면 표시 (404 아님) |
| 소개 랜딩 | 로그아웃 상태로 `https://ledger.example.com/` | `/landing/index.html` 로 이동 (정적 파일, `frontend/dist/landing/`) |
| 비밀번호 재설정 메일 | 로그인 화면 → 비밀번호를 잊으셨나요? → 내 이메일 | 메일 도착, 링크가 `https://…/reset-password#token=` 로 열림 |
| 가입 이메일 인증 (D-50) | 새 이메일로 가입 | "이메일을 인증해 주세요" 화면, 메일 도착, 링크가 `https://…/verify-email#token=` 로 열리고 누르면 가계부가 열림 |
| 약관 화면 | `https://…/terms`, `/privacy` | 운영자·연락처가 실제 값, 시행일이 실제 배포일과 맞음 |
| 간편 로그인 (키를 넣은 경우, §0.6) | 로그인 화면 → 카카오로 계속하기 | 동의 후 앱으로 돌아와 처음이면 가입 화면, 다음부터 바로 로그인. 설정 > 로그인 수단에 연결 표시 |

E2E 점검(`node e2e/run.mjs`)은 테스트 계정을 만들므로 **운영에 돌리지 않는다.** 스테이징이 있다면 `E2E_BASE_URL=https://staging… node e2e/run.mjs`.

## 6. 운영 프로필(`prod`)이 하는 일 — 검증 결과

`SPRING_PROFILES_ACTIVE=prod` 로 실행한 운영 jar 에서 확인 (2026-11-10):

| 항목 | 결과 |
|---|---|
| 필수 비밀값 누락 | `JWT_SECRET` 이 없으면 "JWT_SECRET 환경변수가 설정되지 않았습니다"로 **기동 실패** (잘못된 값으로 뜨지 않음). `MAIL_HOST` 가 없어도 기동 실패 (재설정 링크가 로그에 남지 않게, D-31). 메일 설정이 있어야 가입 이메일 인증(D-50)이 켜진다 — 개발처럼 메일 설정이 없으면 가입 즉시 인증된 것으로 본다 |
| Flyway | 기존 스키마면 "Schema ledger is up to date", 새 DB 면 V1~ 적용 |
| Swagger / OpenAPI | `/swagger-ui.html`, `/v3/api-docs` 404 |
| 헬스체크 | `/actuator/health` → `{"status":"UP"}` (상세 정보 비노출) |
| CORS | 허용 도메인 200, 그 외 403 |
| 오류 응답 | 스택트레이스·내부 메시지 없이 `{success:false, error:{code,message}}` |
| 실제 클라이언트 IP | Tomcat RemoteIpValve(`forward-headers-strategy: native`) — **신뢰 프록시(루프백·사설망)를 거친 요청만** `X-Forwarded-For` 를 인정하고 오른쪽부터 읽는다. 클라이언트가 헤더 맨 앞 값을 매번 바꿔도 같은 IP 로 집계되어 로그인 IP 제한(D-29)을 우회할 수 없음을 확인 |
| 종료 | graceful shutdown (진행 중 요청 최대 20초 대기) |

## 7. 업데이트 배포와 롤백

```bash
# 0) 로컬: PR 을 main 에 합치고 배포할 커밋에 버전 태그 (DEVELOPMENT.md §3-1)
#    git switch main && git pull && git tag -a vX.Y.Z -m "<요약>" && git push origin vX.Y.Z
#    테스트 통과 확인 (./gradlew clean build, npm run lint && npm run build)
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
- 서버의 `.prev` 백업보다 더 이전으로 가야 하면 그 버전 태그를 체크아웃해 다시 빌드·배포한다 (`git switch --detach v2.0.0-beta.1`).

### 7.1 DB 백업·복구

```bash
# 백업 (ledger 스키마만, 운영 접속 정보 사용)
pg_dump "postgresql://postgres.<ref>:<비밀번호>@<pooler-host>:5432/postgres?sslmode=require" \
  --schema=ledger --no-owner --format=custom --file=ledger-$(date +%Y%m%d-%H%M).dump
# 복구 (새 프로젝트 또는 비운 스키마에)
pg_restore --no-owner --dbname="<접속 문자열>" ledger-YYYYMMDD-HHMM.dump
```

**운영 서버에서 백업하기** (2026-11-20 부터, v2.1.0-beta.1 배포 때 처음 사용)
- Supabase 가 PostgreSQL 17 이라 Ubuntu 기본 `pg_dump` 로는 덤프할 수 없다. 서버에 PGDG 저장소의 `postgresql-client-17` 을 설치해 두었다 → `/usr/lib/postgresql/17/bin/pg_dump`
- 접속 정보는 `/etc/shared-ledger/backend.env` 의 `DB_URL`·`DB_USERNAME`·`DB_PASSWORD` 를 읽어 `PGHOST`·`PGPORT`·`PGDATABASE`·`PGUSER`·`PGPASSWORD`(+`PGSSLMODE=require`) 환경변수로 넘긴다. 비밀번호를 명령줄 인자·화면에 남기지 않는다
- 저장 위치 `/var/backups/shared-ledger/` (폴더 700, 파일 600 — `umask 077`), 파일 이름 `ledger-YYYYMMDD-HHMM-before-V{n}.dump`(UTC)
- 덤프 후 `pg_restore --list` 로 표 개수와 `flyway_schema_history` 가 들어 있는지 확인한다

Supabase Pro 플랜은 일일 자동 백업을 제공한다 (대시보드 → Database → Backups). 지금은 **무료 플랜이라 Supabase 백업이 없다** → §7.2 의 매일 자동 덤프가 유일한 정기 백업이다. 수동 덤프는 배포 직전 안전장치다.

### 7.2 매일 자동 백업 (2026-12-01 부터)

파일: `deploy/backup/ledger-backup.sh`(→ `/usr/local/sbin/`), `shared-ledger-backup.service`·`.timer`(→ `/etc/systemd/system/`)

- 매일 **18:30 UTC(한국 새벽 3:30)** ±10분. 서버가 꺼져 있어 놓치면 켜진 뒤 바로 한 번(`Persistent=true`)
- 덤프 → `pg_restore --list` 의 표 개수가 지금 DB 의 표 개수와 같고 `flyway_schema_history` 데이터가 있는지 검증 → 통과해야 저장. 실패하면 서비스가 failed 로 남고 오래된 백업도 지우지 않는다
- 보관 `/var/backups/shared-ledger/`: `daily/` 14일, `weekly/`(일요일) 60일, `monthly/`(1일) 400일 — 주간·월간은 하드 링크라 공간을 더 쓰지 않는다. 배포 전 수동 덤프(`ledger-*-before-V*.dump`, 폴더 바로 아래)는 지우지 않는다
- 마지막 성공 시각: `/var/backups/shared-ledger/last-success`

```bash
# 설치 (처음 한 번, 저장소 루트의 파일을 서버 /tmp 로 올린 뒤)
sudo install -o root -g root -m 755 /tmp/ledger-backup.sh /usr/local/sbin/ledger-backup.sh
sudo install -o root -g root -m 644 /tmp/shared-ledger-backup.service /tmp/shared-ledger-backup.timer /etc/systemd/system/
sudo systemctl daemon-reload && sudo systemctl enable --now shared-ledger-backup.timer
sudo systemctl start shared-ledger-backup          # 지금 한 번 돌려 확인

# 확인
systemctl list-timers shared-ledger-backup.timer   # 다음 실행 시각
systemctl status shared-ledger-backup --no-pager   # 마지막 결과 (failed 면 아래 로그)
journalctl -u shared-ledger-backup -n 20 --no-pager
sudo cat /var/backups/shared-ledger/last-success   # 하루 넘게 지났으면 이상
```

복구는 §7.1 의 `pg_restore` 와 같다(새 프로젝트 또는 비운 `ledger` 스키마에). 서버 디스크에만 있으므로 **서버를 잃으면 백업도 잃는다** — 서버 밖 사본은 §9.

## 8. 운영 체크리스트

- [ ] HTTPS 만 허용 (HTTP → HTTPS 리다이렉트, HSTS) — Refresh 쿠키는 `Secure`
- [ ] 백엔드는 `SERVER_ADDRESS=127.0.0.1`, 방화벽에서 8080 외부 차단
- [ ] `/etc/shared-ledger/backend.env` 권한 600, 저장소에 커밋하지 않음
- [ ] 운영용 `JWT_SECRET`·DB 비밀번호를 새로 생성 (개발 값 재사용 금지)
- [ ] Supabase Data API 비활성화, 네트워크 제한, Pro 플랜 백업
- [ ] 매일 자동 백업(§7.2): `systemctl list-timers shared-ledger-backup.timer` 에 다음 실행이 있고, `last-success` 가 하루 안. 가끔 하나를 골라 복구 연습
- [ ] 로그인 무차별 대입 방어(D-29)는 **서버 메모리** 기준 — 백엔드를 여러 대로 늘리면 Redis 등으로 이전 필요
- [ ] `JWT_SECRET` 을 바꾸면 발급된 Access Token(30분)이 모두 무효가 된다. Refresh Token 은 DB 기반이라 영향 없음 → 사용자는 자동 재발급으로 계속 사용
- [ ] 모니터링: `/actuator/health` 를 서버 안에서 주기 확인, `journalctl -u shared-ledger` 로그. 밖에서는 `GET /api/v1/system/ping`(200) 을 업타임 감시 서비스에 등록
- [ ] 가입 이메일 인증(D-50, V9): 배포 전 DB 백업(§7.1). 배포하면 기존 이메일 가입자 중 메일 소유가 확인되지 않은 계정(간편 로그인 연결 없음)은 다음 로그인 때 인증 메일을 받고, 인증할 때까지 "이메일을 인증해 주세요" 화면만 본다. Gmail 일일 발송 한도(무료 약 500통)를 넘지 않는지 가입 추이를 본다
- [ ] 미인증 계정 정리(D-53, V10): 배포 전 DB 백업(§7.1). 서버가 뜨고 5분 뒤부터 1시간마다 돈다(`app.email-verification.cleanup-*`, 한 번에 50계정). 첫 실행 때 **이 기능 전에 가입한 미인증 계정에 인증 요청 메일을 한 번씩** 보낸다(지우지 않음) — 대상 수는 배포 전에 `select count(*) from ledger.users where email_verified_at is null and deleted_at is null and email is not null` 로 확인하고, 수백 통이면 Gmail 한도를 생각해 나눠 보내지는지(1시간에 50통) 본다. 새 가입 계정은 7일 뒤 삭제, 2일 전 안내. 로그 `journalctl -u shared-ledger | grep '미인증 계정'`. 서버를 여러 대로 늘리면 한 대에서만 돌게 바꾼다
- [ ] 결제 문자 공유받기(D-54): `deploy/nginx.conf` 에 `location = /share`(접속 기록 끄기) 가 생겼다 — 서버 nginx 파일에도 옮긴다(아래 "안전하게 바꾸는 법"). 확인 `curl -sI https://<도메인>/share` 200, 이후 `/var/log/nginx/access.log` 에 `/share` 줄이 없어야 한다. DB 변경 없음
- [ ] 보안 헤더(D-49): `curl -sI https://<도메인>/ | grep -iE 'content-security|permissions-policy|server:'` → CSP·Permissions-Policy 가 있고 `Server: nginx` 에 버전이 없어야 한다. `deploy/nginx.conf`·`deploy/shared-ledger.service` 를 바꾼 배포는 서버의 설정 파일에도 같은 부분을 옮기고 `sudo nginx -t && sudo systemctl reload nginx` / `sudo systemctl daemon-reload && sudo systemctl restart shared-ledger`
  - 서버 파일 위치: nginx `/etc/nginx/conf.d/shared-ledger.conf`(§5.3, `sites-enabled` 아님), systemd `/etc/systemd/system/shared-ledger.service`
  - 안전하게 바꾸는 법 (v2.1.0-beta.10 배포 때 사용): 이전 태그의 템플릿에 도메인만 바꾼 것과 서버 파일이 **같을 때만** 새 템플릿으로 교체한다. 다르면 서버에서 직접 고친 부분이 있다는 뜻이니 손으로 옮긴다. 교체 전 원본은 `<파일>.bak-YYYYMMDD-HHMM`(UTC)로 남기고, `nginx -t` 가 실패하면 원본으로 되돌린다. 백업 파일 이름이 `.conf` 로 끝나지 않아야 nginx 가 함께 읽지 않는다
- [ ] 운영 도메인을 바꾸면 함께 바꿀 곳: 랜딩 `index.html` 의 `canonical`·`og:url`·`og:image`, `public/robots.txt` 의 `Sitemap`, `public/sitemap.xml` 의 주소, `backend.env` 의 `APP_PUBLIC_URL`·`CORS_ALLOWED_ORIGINS`, 간편 로그인 콜백 주소(§0.6)
- [ ] 검색 노출: `robots.txt` 는 랜딩·약관·처리방침만 허용한다. 확인 `curl -s https://<도메인>/robots.txt` 가 HTML 이 아니라 이 파일 내용이어야 한다

## 9. 아직 하지 않은 것 (필요 시)

- DB 백업의 서버 밖 사본 — 지금 매일 백업(§7.2)은 같은 서버 디스크에만 있다
- 외부 가동 감시(업타임 알림) — `GET /api/v1/system/ping` 을 감시 서비스에 등록
- 컨테이너(Docker) 이미지 — 이 개발 PC 에서 Docker 를 쓸 수 없어 만들지 않았다
- CI/CD 파이프라인 (빌드·테스트·배포 자동화)
- 영수증 첨부용 Supabase Storage (D-14, MVP 이후)
