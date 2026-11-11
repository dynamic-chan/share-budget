# 배포 준비 — 직접 해야 할 일

시범 운영 구성(2026-11-10 결정): **Oracle Cloud 무료 VM + DuckDNS + Gmail SMTP + Supabase 운영 프로젝트**.
Oracle 전에 AWS로 먼저 써 보려면 1번 대신 **1-B**를 한다.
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

## 1-B. (대안) AWS로 먼저 해 보기 — 1번 대신

Oracle 가입 전에 맛보기로 쓸 때. 2~5번은 그대로 하되, **무료 플랜은 리전이 시드니(ap-southeast-2)로 고정**되므로 4번의 운영 Supabase도 **Oceania (Sydney)** 에 만든다.
"고급 기능 활성화" 는 유료 전환이 먼저이고 되돌릴 수 없으니 누르지 않는다. 나중에 Oracle로 옮길 때 서울 Supabase로 데이터를 한 번 옮긴다.
자세한 내용은 [DEPLOYMENT.md §0.5](DEPLOYMENT.md#05-대안-aws-ec2-로-먼저-해-보기).

- [ ] https://aws.amazon.com/free/ 에서 가입 → **Free 플랜** 선택 (6개월 또는 크레딧 소진 시 종료, 그 전엔 청구 없음)
- [ ] 로그인 시 MFA(인증 앱·패스키)가 걸려 있는지 확인 (무료 플랜 콘솔에선 설정 화면이 잠겨 있을 수 있다)
- [ ] 남은 크레딧은 콘솔 홈의 무료 플랜 위젯에서 가끔 확인
- [ ] 콘솔 리전: **아시아 태평양(시드니) ap-southeast-2** (무료 플랜은 변경 불가)
- [ ] EC2 → 인스턴스 시작
  - [ ] 이미지: **Ubuntu Server 24.04 LTS** (t4g면 Arm, t3면 x86)
  - [ ] 유형: **t4g.small** 또는 **t3.small** (2GB, "프리 티어 사용 가능" 표시 확인)
  - [ ] 키 페어 새로 만들기 → `.pem` 내려받아 보관 (다시 못 받는다)
  - [ ] 보안 그룹: SSH 22 = **내 IP만**, HTTP 80·HTTPS 443 = 모든 곳
  - [ ] 스토리지: gp3 20GB
- [ ] **탄력적 IP** 할당 → 인스턴스에 연결 (연결 안 된 탄력적 IP는 요금이 나간다)
- [ ] 이 PC에서 접속 확인 (PowerShell):
  ```powershell
  icacls .\<키>.pem /inheritance:r /grant:r "$($env:USERNAME):(R)"
  ssh -i .\<키>.pem ubuntu@<탄력적 IP>
  ```
- 만들지 말 것: NAT 게이트웨이, 로드밸런서, RDS

## 2. 도메인 (DuckDNS, 무료)

- [ ] https://www.duckdns.org 로그인 (GitHub·Google 계정)
- [ ] 하위 도메인 만들기 (예: `shared-ledger` → `shared-ledger.duckdns.org`)
- [ ] current ip 에 VM 의 **예약 공인 IP**(AWS면 탄력적 IP) 입력 후 update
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
| 서버 | Oracle / AWS | AWS면 처리방침의 위탁 회사도 바꾼다 |
| VM 공인 IP | `152.70.x.x` | AWS면 탄력적 IP |
| DuckDNS 주소 | `shared-ledger.duckdns.org` | |
| SSH 접속 확인 | 됨 / 안 됨 | 안 되면 오류 메시지 |
| 운영 리전 | Oracle: 서울/춘천 + Supabase: 서울 (AWS면 둘 다 시드니) | 처리방침의 저장 위치에 반영 |
| 운영자 이름·문의 이메일 | | 처리방침·약관에 반영 |
| 보내는 Gmail 주소 | | 앱 비밀번호는 전달하지 않는다 |

이후 진행(함께): 서버 패키지 설치·방화벽 → HTTPS 인증서 → `backend.env` 작성(비밀값은 서버에서 직접 입력) → 빌드·첫 배포 → [DEPLOYMENT.md §5.4](DEPLOYMENT.md) 점검표.
