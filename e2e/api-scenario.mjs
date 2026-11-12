// 전체 기능 시나리오 + 보안 매트릭스 (실제 서버, 프론트 프록시 경유)
// 실행: node e2e/api-scenario.mjs   (E2E_BASE_URL 로 대상 변경, 기본 http://localhost:5173)
import { call, check, cleanup, requireServer, section, signup, summary, PASSWORD } from './lib/api.mjs'

await requireServer()

const SECRET_TITLE = 'B비밀지출XYZ'
const SECRET_AMOUNT = 77777
const M = 'from=2026-11-01&to=2026-11-30'
const q = encodeURIComponent

section('1. 인증·회원')
const A = await signup('관리자A')
const B = await signup('구성원B')
const C = await signup('외부인C')
let [s, d] = await call('GET', `/auth/email-availability?email=${q(A.email.toUpperCase())}`)
check('이메일 중복 확인 (대소문자 무시)', d.data?.available === false)
;[s, d] = await call('POST', '/auth/signup', undefined, { email: A.email, password: PASSWORD, nickname: '중복', agreedToTerms: true })
check('중복 가입 → 409', s === 409 && d.error.code === 'DUPLICATE_EMAIL')
;[s, d] = await call('POST', '/auth/login', undefined, { email: A.email, password: 'wrong1234' })
check('틀린 비밀번호 → 401', s === 401 && d.error.code === 'INVALID_CREDENTIALS')
;[s, d] = await call('POST', '/auth/signup', undefined, { email: 'bad', password: 'short', nickname: '', agreedToTerms: true })
check('입력 검증 → 400 필드 오류 3개', s === 400 && new Set(d.error.fieldErrors.map((f) => f.field)).size === 3)
;[s, d] = await call('POST', '/auth/signup', undefined, { email: `noagree-${Date.now()}@example.com`, password: PASSWORD, nickname: '미동의' })
check('약관 미동의 가입 → 400 (D-32)', s === 400 && d.error.fieldErrors.some((f) => f.field === 'agreedToTerms'))
;[s, d] = await call('POST', '/auth/password-reset/request', undefined, { email: `nobody-${Date.now()}@example.com` })
check('없는 이메일 재설정 요청 → 200 (가입 여부 비노출, D-31)', s === 200 && d.success === true)
;[s, d] = await call('POST', '/auth/password-reset/confirm', undefined, { token: 'not-a-real-token', newPassword: 'newpass123' })
check('잘못된 재설정 토큰 → 400', s === 400 && d.error.code === 'PASSWORD_RESET_TOKEN_INVALID')
;[s, d] = await call('GET', '/users/me', A.token)
check('내 정보 + 개인 가계부 id', s === 200 && d.data.personalBookId === A.personal)
check('토큰 없이 → 401', (await call('GET', '/users/me'))[0] === 401)
check('위조 토큰 → 401', (await call('GET', '/users/me', 'abc.def.ghi'))[0] === 401)

section('2. 가계부·초대·구성원')
;[s, d] = await call('POST', '/books', A.token, { name: 'E2E 가계부', color: '#2563EB' })
const book = d.data.id
check('공유 가계부 생성 (관리자)', s === 201 && d.data.myRole === 'ADMIN')
const code = (await call('POST', `/books/${book}/invitations`, A.token, { type: 'CODE', maxUses: 1 }))[1].data.code
;[s, d] = await call('POST', `/invitations/${code}/accept`, B.token)
check('B 코드 초대 수락', s === 200 && d.data.myRole === 'MEMBER')
check('인원 소진 → 410', (await call('POST', `/invitations/${code}/accept`, C.token))[0] === 410)
const ucode = (await call('POST', `/books/${book}/invitations`, A.token, { type: 'USER', email: C.email }))[1].data.code
check('C 받은 초대 표시', (await call('GET', '/users/me/invitations', C.token))[1].data.length === 1)
check('C 거절', (await call('POST', `/invitations/${ucode}/decline`, C.token))[0] === 200)
;[s, d] = await call('POST', `/books/${A.personal}/invitations`, A.token, { type: 'CODE' })
check('개인 가계부 초대 금지', d.error?.code === 'PERSONAL_BOOK_RESTRICTED')
check('일반 구성원 가계부 수정 → 403', (await call('PATCH', `/books/${book}`, B.token, { name: 'x' }))[0] === 403)
;[s, d] = await call('DELETE', `/books/${book}/members/me`, A.token)
check('마지막 관리자 나가기 → 409', d.error?.code === 'LAST_ADMIN')

section('3. 거래')
const cats = Object.fromEntries((await call('GET', `/books/${book}/categories`, A.token))[1].data.map((c) => [c.name, c.id]))
const tx = `/books/${book}/transactions`
;[s, d] = await call('POST', tx, A.token, { type: 'EXPENSE', title: '장보기', amount: 30001, transactionDate: '2026-11-03', categoryId: cats['장보기'] })
const t1 = d.data
check('A 지출 1/N (나머지 1원은 결제자)', JSON.stringify(t1.shares.map((x) => x.amount).sort()) === '[15000,15001]')
const ratioShares = [{ userId: A.id, ratio: 70 }, { userId: B.id, ratio: 30 }]
;[s, d] = await call('POST', tx, B.token, { type: 'EXPENSE', title: '숙소', amount: 100000, transactionDate: '2026-11-04', shareType: 'RATIO', shares: ratioShares })
const t2 = d.data
const t2Shares = Object.fromEntries(t2.shares.map((x) => [x.userId, x.amount]))
check('B 지출 비율 70/30', t2Shares[A.id] === 70000 && t2Shares[B.id] === 30000)
;[s, d] = await call('POST', tx, B.token, { type: 'EXPENSE', visibility: 'PRIVATE', title: SECRET_TITLE, amount: SECRET_AMOUNT, transactionDate: '2026-11-05' })
check('공유 가계부에 나만 보기 새로 만들기 → 400 (D-34)', s === 400 && d.error.code === 'PRIVATE_NOT_ALLOWED_IN_SHARED_BOOK')
// 나만 볼 지출은 개인 가계부에 (D-34)
const personalTx = `/books/${B.personal}/transactions`
;[s, d] = await call('POST', personalTx, B.token, { type: 'EXPENSE', title: SECRET_TITLE, amount: SECRET_AMOUNT, transactionDate: '2026-11-05', payerId: A.id })
const tp = d.data
check('B 개인 가계부 지출 (결제자는 본인으로 강제, PRIVATE)', s === 201 && tp.payer.userId === B.id && tp.visibility === 'PRIVATE')
check('B 의 정리할 나만 보기 0건', (await call('GET', `${tx}/private-summary`, B.token))[1].data?.count === 0)
;[s, d] = await call('POST', tx, A.token, { type: 'INCOME', title: '환급', amount: 20000, transactionDate: '2026-11-06' })
check('A 수입 (부담 내역 없음)', s === 201 && d.data.shares.length === 0)
check('B가 A 거래 수정 → 403', (await call('PUT', `${tx}/${t1.id}`, B.token, { type: 'EXPENSE', title: '수정', amount: 1, transactionDate: '2026-11-03', version: t1.version }))[0] === 403)
const body2 = { type: 'EXPENSE', title: '숙소(관리자 수정)', amount: 100000, transactionDate: '2026-11-04', shareType: 'RATIO', shares: ratioShares, version: t2.version }
;[s, d] = await call('PUT', `${tx}/${t2.id}`, A.token, body2)
check('관리자 A가 B의 공유 거래 수정', s === 200)
const t2v = d.data.version
;[s, d] = await call('PUT', `${tx}/${t2.id}`, A.token, { ...body2, title: '늦은 수정' })
check('이전 버전으로 수정 → 409', d.error?.code === 'CONCURRENT_MODIFICATION')
;[s, d] = await call('POST', tx, A.token, { type: 'EXPENSE', title: 'x', amount: 10.5, transactionDate: '2026-11-03' })
check('원 단위가 아닌 금액 → 400', d.error?.code === 'INVALID_AMOUNT')
;[s, d] = await call('GET', `${tx}?keyword=${q('숙소')}&${M}`, A.token)
check('키워드 검색', d.data.totalElements === 1)

section('4. 보안 매트릭스 (비구성원 404 · 비로그인 401 · PRIVATE 유출 없음)')
const reads = [`/books/${book}`, `/books/${book}/members`, `/books/${book}/categories`, `/books/${book}/payment-methods`,
  `${tx}?${M}`, `${tx}/${t1.id}`, `/books/${book}/calendar?month=2026-11`, `/books/${book}/summary?${M}`,
  `/books/${book}/stats/monthly?month=2026-11`, `/books/${book}/stats/categories?month=2026-11`,
  `/books/${book}/stats/members?month=2026-11`, `/books/${book}/stats/yearly?year=2026`,
  `/books/${book}/budgets?month=2026-11`, `/books/${book}/settlements`, `/books/${book}/settlements/preview?${M}`]
const outsider = await Promise.all(reads.map(async (p) => (await call('GET', p, C.token))[0]))
check(`비구성원 C: 조회 API ${reads.length}개 모두 404`, outsider.every((x) => x === 404), outsider.every((x) => x === 404) ? '' : JSON.stringify(outsider))
const anon = await Promise.all(reads.map(async (p) => (await call('GET', p))[0]))
check(`비로그인: 조회 API ${reads.length}개 모두 401`, anon.every((x) => x === 401), anon.every((x) => x === 401) ? '' : JSON.stringify(anon))
check('A가 B의 개인 가계부 거래 상세 → 404', (await call('GET', `${personalTx}/${tp.id}`, A.token))[0] === 404)
check('A가 B의 개인 가계부 거래 삭제 → 404', (await call('DELETE', `${personalTx}/${tp.id}`, A.token))[0] === 404)
check('A가 B의 개인 가계부 거래를 공유 가계부 경로로 조회 → 404', (await call('GET', `${tx}/${tp.id}`, A.token))[0] === 404)
;[s, d] = await call('POST', `${tx}/${t1.id}/move-to-personal`, A.token)
check('공개 거래는 개인 가계부로 옮길 수 없음 → 400', s === 400 && d.error.code === 'NOT_MOVABLE_TRANSACTION')
check('남의 개인 거래 옮기기 → 404', (await call('POST', `${tx}/${tp.id}/move-to-personal`, A.token))[0] === 404)
const scan = [...reads, '/dashboard?month=2026-11', `${tx}?visibility=PRIVATE&${M}`, `${tx}?keyword=${q(SECRET_TITLE)}&${M}`]
const leaks = []
for (const p of scan) {
  const text = JSON.stringify((await call('GET', p, A.token))[1])
  if (text.includes(SECRET_TITLE) || text.includes(String(SECRET_AMOUNT))) leaks.push(p)
}
check(`A의 조회 응답 ${scan.length}개 어디에도 B의 개인 거래명·금액 없음`, leaks.length === 0, leaks.length ? JSON.stringify(leaks) : '')
check('작성자 B 본인에게는 개인 가계부에서 보임', JSON.stringify((await call('GET', `${personalTx}?${M}`, B.token))[1]).includes(SECRET_TITLE))

section('5. 통계·대시보드 (공유 통계는 BOOK 거래만, D-03)')
;[s, d] = await call('GET', `/books/${book}/stats/monthly?month=2026-11`, B.token)
check('월 지출 130,001 (B 의 개인 지출은 공유 통계에 없음)', d.data.current.expense === 130001, JSON.stringify(d.data.current))
const bal = Object.fromEntries((await call('GET', `/books/${book}/stats/members?month=2026-11`, A.token))[1].data.members.map((m) => [m.userId, m.balance]))
check('구성원 잔액 A −55,000 / B +55,000 (A 결제 30,001 − 부담 85,001)', bal[A.id] === -55000 && bal[B.id] === 55000, JSON.stringify(bal))
const dash = (await call('GET', '/dashboard?month=2026-11', A.token))[1].data
const card = dash.sharedBooks.find((c) => c.bookId === book)
check('대시보드 공유 카드 지출 130,001 · 내 부담 85,001', card.expense === 130001 && card.myBurden === 85001)
check('대시보드에 가계부 간 합산 잔액 필드 없음 (D-18)', !['total', 'totalBalance', 'balance'].some((k) => k in dash))

section('6. 예산')
;[s, d] = await call('PUT', `/books/${book}/budgets`, A.token, { month: '2026-11', total: 120000, categories: [{ categoryId: cats['장보기'], amount: 50000 }] })
check('예산 설정 + 초과 판정', s === 200 && d.data.total.exceeded && d.data.categories[0].spent === 30001)
check('일반 구성원 예산 설정 → 403', (await call('PUT', `/books/${book}/budgets`, B.token, { month: '2026-11', total: 1 }))[0] === 403)

section('7. 정산')
d = (await call('GET', `/books/${book}/settlements/preview?${M}`, B.token))[1].data
const transfers = d.transfers.map((t) => [t.fromUserId, t.toUserId, t.amount])
check('미리보기: A → B 55,000원 송금 1회', JSON.stringify(transfers) === JSON.stringify([[A.id, B.id, 55000]]), JSON.stringify(transfers))
;[s, d] = await call('POST', `/books/${book}/settlements`, B.token, { from: '2026-11-01', to: '2026-11-30' })
const sid = d.data?.id
check('B 정산 요청', s === 201)
;[s, d] = await call('PUT', `${tx}/${t2.id}`, A.token, { ...body2, title: '잠금 확인', version: t2v + 1 })
check('정산에 포함된 거래 수정 → 409 잠금', d.error?.code === 'TRANSACTION_LOCKED_BY_SETTLEMENT')
;[s, d] = await call('POST', `/books/${book}/settlements`, A.token, { from: '2026-11-01', to: '2026-11-30' })
check('같은 거래 이중 정산 불가', d.error?.code === 'NOTHING_TO_SETTLE')
check('관리자 A 완료 처리', (await call('POST', `/books/${book}/settlements/${sid}/complete`, A.token))[1].data?.status === 'COMPLETED')
check('요청자 B 취소 → 잠금 해제', (await call('POST', `/books/${book}/settlements/${sid}/cancel`, B.token, { reason: '재계산' }))[1].data?.status === 'CANCELED')
;[s, d] = await call('POST', `/books/${book}/settlements`, B.token, { from: '2026-11-01', to: '2026-11-30', previousSettlementId: sid })
check('재계산 (이전 정산 연결)', s === 201 && d.data.previousSettlementId === sid)

section('8. 정리')
await cleanup(A, B, C)
process.exitCode = summary('API 시나리오') ? 0 : 1
