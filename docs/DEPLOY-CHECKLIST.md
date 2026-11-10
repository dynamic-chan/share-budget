# 배포 준비 — 직접 해야 할 일

시범 운영 구성(2026-11-10 결정): **Oracle Cloud 무료 VM + DuckDNS + Gmail SMTP + Supabase 운영 프로젝트**.
계정·결제 정보가 필요한 일이라 직접 해야 한다. 끝나면 맨 아래 "전달할 것"을 알려 주면 서버 설정과 첫 배포를 함께 진행한다.
자세한 명령어는 [DEPLOYMENT.md §0](DEPLOYMENT.md#0-시범-운영-구성-2026-11-10-결정-oracle-cloud-무료-vm--duckdns--gmail).

> ⚠ 비밀번호·앱 비밀번호·DB 접속 정보는 **채팅이나 저장소에 붙여 넣지 않는다.** 서버의 `/etc/shared-ledger/backend.env` 에만 넣는다.

## 1. Oracle Cloud 가입과 VM

- [ ] https://www.oracle.com/cloud/free/ 에서 가입
  - [ ] **홈 리전: 서울(ap-seoul-1) 또는 춘천(ap-chuncheon-1)** — 가입 후 바꿀 수 없다
  - 카드 확인 절차가 있지만 Always Free 자원만 쓰면 요금이 나가지 않는다
- [ ] Compute → Instances → 인스턴스 만들기
  - [ ] 이미지: **Ubuntu 24.04**
  - [ ] 모양: **VM.Standard.A1.Flex** (Ampere, 1~2 OCPU / 6~12GB)
  - [ ] SSH 키: 이 PC의 공개 키를 등록하거나, 생성 화면에서 개인 키를 내려받아 안전한 곳에 보관
  - "Out of capacity" 가 나오면 다른 가용 도메인을 고르거나 시간을 두고 다시 시도
- [ ] 공인 IP를 **예약(Reserved) 공인 IP** 로 바꿔 붙이기 (인스턴스를 다시 만들어도 주소 유지)
- [ ] Networking → VCN → Security List 에 **TCP 80, 443 인바운드 허용** 추가
- [ ] 이 PC에서 접속 확인: `ssh -i <개인키> ubuntu@<공인 IP>`

## 2. 도메인 (DuckDNS, 무료)

- [ ] https://www.duckdns.org 로그인 (GitHub·Google 계정)
- [ ] 하위 도메인 만들기 (예: `shared-ledger` → `shared-ledger.duckdns.org`)
- [ ] current ip 에 VM 의 **예약 공인 IP** 입력 후 update
- [ ] 확인: `nslookup <이름>.duckdns.org` 가 VM IP 를 돌려준다

## 3. 메일 (Gmail SMTP — 비밀번호 재설정 메일)

- [ ] 보내는 용도의 Gmail 계정 정하기 (개인 메인 계정과 분리 권장)
- [ ] 그 계정의 **2단계 인증** 켜기
- [ ] https://myaccount.google.com/apppasswords 에서 **앱 비밀번호(16자리)** 발급 → 안전한 곳에 보관 (채팅에 붙여 넣지 않기)

## 4. 운영용 Supabase 프로젝트 (개발 DB 와 분리)

- [ ] 새 프로젝트 만들기 — 리전 **Northeast Asia (Seoul)**
- [ ] DB 비밀번호는 **새로 생성** (개발 DB 비밀번호 재사용 금지)
- [ ] Project Settings → Data API **비활성화** (D-22)
- [ ] Connect → **Session pooler** 접속 정보(호스트·사용자) 확인 — 비밀번호는 보관만
- 무료 플랜은 7일 미사용 시 일시정지·자동 백업 없음. 사용자가 늘면 Pro 플랜 검토

## 5. 문서에 들어갈 정보 정하기

- [ ] **개인정보 보호책임자 이름**(또는 운영자명)과 **문의 이메일** — 개인정보처리방침에 공개된다
  - 지금은 예시 값(`운영자 이름`, `contact@example.com`)이 들어가 있어 공개 전에 반드시 바꿔야 한다

## 6. 전달할 것 (준비가 끝나면)

| 항목 | 예 | 비고 |
|---|---|---|
| VM 공인 IP | `152.70.x.x` | |
| DuckDNS 주소 | `shared-ledger.duckdns.org` | |
| SSH 접속 확인 | 됨 / 안 됨 | 안 되면 오류 메시지 |
| 운영 리전 | Oracle: 서울/춘천, Supabase: 서울 | 처리방침의 저장 위치에 반영 |
| 운영자 이름·문의 이메일 | | 처리방침·약관에 반영 |
| 보내는 Gmail 주소 | | 앱 비밀번호는 전달하지 않는다 |

이후 진행(함께): 서버 패키지 설치·방화벽 → HTTPS 인증서 → `backend.env` 작성(비밀값은 서버에서 직접 입력) → 빌드·첫 배포 → [DEPLOYMENT.md §5.4](DEPLOYMENT.md) 점검표.
