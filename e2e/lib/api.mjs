// E2E 공통: 실제 서버 API 호출·테스트 계정·결과 집계 (외부 의존성 없음, Node 22+)
export const BASE_URL = (process.env.E2E_BASE_URL ?? 'http://localhost:5173').replace(/\/$/, '')
export const API = `${BASE_URL}/api/v1`
export const PASSWORD = 'e2eTest1234'

const results = []

/** API 호출 → [status, body]. 실패 응답도 예외 없이 돌려준다 */
export async function call(method, path, token, body) {
  const res = await fetch(API + path, {
    method,
    headers: { 'Content-Type': 'application/json; charset=utf-8', ...(token ? { Authorization: `Bearer ${token}` } : {}) },
    body: body === undefined ? undefined : JSON.stringify(body),
  })
  const text = await res.text()
  let data
  try { data = JSON.parse(text) } catch { data = { raw: text } }
  return [res.status, data]
}

/** 고유한 테스트 계정 생성 (e2e-*@example.com). 끝나면 cleanup() 으로 탈퇴 처리 */
export async function signup(nickname) {
  const email = `e2e-${Date.now().toString(36)}${Math.random().toString(36).slice(2, 7)}@example.com`
  const [s, d] = await call('POST', '/auth/signup', undefined, { email, password: PASSWORD, nickname, agreedToTerms: true, atLeast14: true })
  if (s !== 201) throw new Error(`테스트 계정 생성 실패 (${s}): ${JSON.stringify(d)}`)
  return { email, nickname, token: d.data.accessToken, id: d.data.user.id, personal: d.data.user.personalBookId }
}

export function check(label, ok, detail = '') {
  results.push({ label, ok: !!ok })
  console.log(`${ok ? 'PASS' : 'FAIL'}  ${label}${detail ? ' ' + detail : ''}`)
}

export function section(title) {
  console.log(`\n=== ${title}`)
}

/** 일반 구성원부터 탈퇴 (유일 관리자는 다른 구성원이 있으면 탈퇴 불가 — D-13) */
export async function cleanup(...usersAdminFirst) {
  for (const u of [...usersAdminFirst].reverse()) {
    const [s] = await call('DELETE', '/users/me', u.token, { password: PASSWORD })
    check(`정리: ${u.email} 탈퇴`, s === 200)
  }
}

export function summary(name) {
  const passed = results.filter((r) => r.ok).length
  console.log(`--- ${name}: ${passed}/${results.length} 통과`)
  return passed === results.length
}

/** 서버가 떠 있는지 먼저 확인 (안 떠 있으면 바로 안내하고 종료) */
export async function requireServer() {
  try {
    const res = await fetch(`${API}/system/ping`)
    if (res.ok) return
  } catch { /* 아래에서 안내 */ }
  console.error(`서버에 연결할 수 없습니다: ${API}\n백엔드(./gradlew bootRun)와 프론트(npm run dev)를 먼저 실행하세요.`)
  process.exit(2)
}
