// 화면 점검: 모든 화면을 헤드리스 Chrome 으로 열어 JS 오류·콘솔 오류·실패한 API(4xx/5xx)·오류 문구·가로 넘침을 찾는다.
// 실행: node e2e/ui-smoke.mjs   (CHROME_PATH 로 브라우저 경로 지정 가능)
// Chrome DevTools Protocol 을 Node 내장 WebSocket 으로 직접 사용한다 (외부 의존성 없음).
import { spawn } from 'node:child_process'
import { existsSync, mkdtempSync, rmSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { BASE_URL, PASSWORD, call, cleanup, requireServer, signup } from './lib/api.mjs'

await requireServer()
const sleep = (ms) => new Promise((r) => setTimeout(r, ms))

// ------------------------------------------------------------------ 테스트 데이터
const A = await signup('화면점검A')
const B = await signup('화면점검B')
const book = (await call('POST', '/books', A.token, { name: '화면 점검', color: '#2563EB' }))[1].data.id
await call('POST', `/invitations/${(await call('POST', `/books/${book}/invitations`, A.token, { type: 'CODE' }))[1].data.code}/accept`, B.token)
const cats = (await call('GET', `/books/${book}/categories?type=EXPENSE`, A.token))[1].data
const month = new Date().toISOString().slice(0, 7)
const day = `${month}-01`
const txId = (await call('POST', `/books/${book}/transactions`, A.token, { type: 'EXPENSE', title: '장보기', amount: 32000, transactionDate: day, categoryId: cats[0].id }))[1].data.id
await call('POST', `/books/${book}/transactions`, B.token, { type: 'EXPENSE', title: '택시', amount: 12000, transactionDate: day })
await call('POST', `/books/${book}/transactions`, B.token, { type: 'EXPENSE', visibility: 'PRIVATE', title: '개인', amount: 5000, transactionDate: day })
await call('POST', `/books/${A.personal}/transactions`, A.token, { type: 'INCOME', title: '급여', amount: 3000000, transactionDate: day })
await call('PUT', `/books/${book}/budgets`, A.token, { month, total: 100000, categories: [] })
const settlementId = (await call('POST', `/books/${book}/settlements`, A.token, { from: day, to: day }))[1].data.id
const inviteCode = (await call('POST', `/books/${book}/invitations`, A.token, { type: 'CODE' }))[1].data.code

const b = `/books/${book}`
const routes = ['/', '/books', '/settings', '/more', `/invite/${inviteCode}`,
  `${b}/calendar`, `${b}/transactions`, `${b}/transactions/new`, `${b}/transactions/${txId}`, `${b}/transactions/${txId}/edit`,
  `${b}/stats`, `${b}/budgets`, `${b}/settlements`, `${b}/settlements/${settlementId}`, `${b}/members`,
  `/books/${A.personal}/calendar`, `/books/${A.personal}/members`]

// ------------------------------------------------------------------ Chrome
const chromePath = [process.env.CHROME_PATH, 'C:/Program Files/Google/Chrome/Application/chrome.exe',
  'C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe', '/Applications/Google Chrome.app/Contents/MacOS/Google Chrome',
  '/usr/bin/google-chrome', '/usr/bin/chromium'].find((p) => p && existsSync(p))
if (!chromePath) { console.error('Chrome/Edge 를 찾을 수 없습니다. CHROME_PATH 를 지정하세요.'); process.exit(2) }

const profile = mkdtempSync(join(tmpdir(), 'sl-e2e-'))
const port = 9400 + Math.floor(Math.random() * 400)
const chrome = spawn(chromePath, ['--headless=new', `--remote-debugging-port=${port}`, `--user-data-dir=${profile}`,
  '--no-first-run', '--no-default-browser-check', 'about:blank'], { stdio: 'ignore' })

let target
for (let i = 0; i < 75 && !target; i++) {
  await sleep(200)
  try { target = (await (await fetch(`http://127.0.0.1:${port}/json/list`)).json()).find((t) => t.type === 'page') } catch { /* 기동 대기 */ }
}
const ws = new WebSocket(target.webSocketDebuggerUrl)
await new Promise((r) => ws.addEventListener('open', r, { once: true }))

let seq = 0
const pending = new Map()
const inflight = new Set()
let issues = []
ws.addEventListener('message', (e) => {
  const m = JSON.parse(e.data)
  if (m.id && pending.has(m.id)) { pending.get(m.id)(m); pending.delete(m.id); return }
  if (m.method === 'Network.requestWillBeSent') inflight.add(m.params.requestId)
  if (m.method === 'Network.loadingFinished' || m.method === 'Network.loadingFailed') inflight.delete(m.params.requestId)
  if (m.method === 'Runtime.exceptionThrown') issues.push('JS 예외: ' + (m.params.exceptionDetails.exception?.description ?? m.params.exceptionDetails.text).split('\n')[0])
  if (m.method === 'Runtime.consoleAPICalled' && m.params.type === 'error') issues.push('콘솔 오류: ' + m.params.args.map((a) => a.value ?? a.description).join(' ').slice(0, 160))
  if (m.method === 'Network.responseReceived' && m.params.response.url.includes('/api/') && m.params.response.status >= 400)
    issues.push(`API ${m.params.response.status}: ${m.params.response.url.replace(BASE_URL, '')}`)
})
const send = (method, params = {}) => new Promise((resolve, reject) => {
  const id = ++seq
  pending.set(id, (m) => (m.error ? reject(new Error(`${method}: ${m.error.message}`)) : resolve(m.result)))
  ws.send(JSON.stringify({ id, method, params }))
})

/** 로딩 표시([role=status])와 진행 중인 요청이 없는 상태가 800ms 이어질 때까지 기다린다 (최대 12초) */
async function waitIdle() {
  const start = Date.now()
  let quietSince = 0
  await sleep(400)
  while (Date.now() - start < 12000) {
    const { result } = await send('Runtime.evaluate', { returnByValue: true,
      expression: "document.readyState === 'complete' && document.querySelectorAll('[role=status]').length === 0 && !!document.querySelector('main, h1')" })
    if (result.value && inflight.size === 0) {
      quietSince ||= Date.now()
      if (Date.now() - quietSince >= 800) return
    } else quietSince = 0
    await sleep(200)
  }
  issues.push('12초 안에 로딩이 끝나지 않음')
}

const ERROR_TEXTS = ['불러오지 못했어요', '문제가 발생했어요', '찾을 수 없어요', '연결할 수 없어요', '알 수 없는 오류']
async function inspect(route) {
  issues = []
  inflight.clear()
  await send('Page.navigate', { url: BASE_URL + route })
  await waitIdle()
  const { result } = await send('Runtime.evaluate', { returnByValue: true,
    expression: '({ text: document.body.innerText, overflow: document.documentElement.scrollWidth > window.innerWidth })' })
  const shown = ERROR_TEXTS.filter((t) => result.value.text.includes(t))
  if (shown.length) issues.push('오류 화면 문구: ' + shown.join(', '))
  if (result.value.overflow) issues.push('가로 스크롤 발생 (화면보다 넓음)')
  return [...new Set(issues)]
}

let failed = 0
let checked = 0
try {
  await send('Page.enable'); await send('Runtime.enable'); await send('Network.enable')
  await send('Page.navigate', { url: `${BASE_URL}/login` }); await sleep(1500)
  // 브라우저 안에서 로그인 → HttpOnly Refresh 쿠키가 생기고, 이후 화면 이동마다 앱이 세션을 복구한다
  await send('Runtime.evaluate', { awaitPromise: true, expression:
    `fetch('/api/v1/auth/login',{method:'POST',headers:{'Content-Type':'application/json'},credentials:'include',body:JSON.stringify({email:${JSON.stringify(A.email)},password:${JSON.stringify(PASSWORD)}})}).then(r=>r.status)` })

  // 자체 검증: 일부러 없는 가계부를 열어 오류를 잡아내는지 확인 (못 잡으면 점검 결과를 믿을 수 없음)
  await send('Emulation.setDeviceMetricsOverride', { width: 390, height: 844, deviceScaleFactor: 1, mobile: true })
  const control = await inspect('/books/999999999/calendar')
  if (control.length === 0) throw new Error('점검 도구 이상: 없는 가계부 화면의 오류를 잡지 못했습니다.')
  console.log('자체 검증 PASS (없는 가계부 화면에서 오류 검출)')

  for (const [w, h] of [[390, 844], [1440, 900]]) {
    await send('Emulation.setDeviceMetricsOverride', { width: w, height: h, deviceScaleFactor: 1, mobile: w < 600 })
    for (const route of routes) {
      const found = await inspect(route)
      checked++
      if (found.length) failed++
      console.log(`${found.length ? 'FAIL' : 'PASS'}  [${w}] ${route.replace(String(book), ':book')}${found.length ? '\n      ' + found.join('\n      ') : ''}`)
    }
  }
} finally {
  ws.close()
  chrome.kill()
  await cleanup(A, B)
  try { rmSync(profile, { recursive: true, force: true }) } catch { /* Chrome 이 아직 파일을 잡고 있을 수 있음 */ }
}

console.log(`--- 화면 점검: ${checked - failed}/${checked} 정상`)
process.exitCode = failed === 0 && checked > 0 ? 0 : 1
