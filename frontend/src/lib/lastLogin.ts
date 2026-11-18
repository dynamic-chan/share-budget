import type { OAuthProviderId } from '@/api/users'

/**
 * 이 기기에서 마지막으로 로그인한 방법 — 로그인 화면에 "최근 사용"으로 표시한다.
 * 어떤 방법을 썼는지만 담고(계정 정보 없음), 로그아웃해도 지우지 않는다. 저장소를 못 쓰면 표시하지 않을 뿐이다.
 */
export type LoginMethod = 'email' | OAuthProviderId

const STORAGE_KEY = 'shared-ledger:last-login'
const METHODS: readonly LoginMethod[] = ['email', 'kakao', 'google']

export function lastLoginMethod(): LoginMethod | null {
  try {
    const value = localStorage.getItem(STORAGE_KEY)
    return METHODS.find((m) => m === value) ?? null
  } catch {
    return null
  }
}

export function rememberLoginMethod(method: string | null | undefined) {
  const known = METHODS.find((m) => m === method)
  if (!known) return
  try {
    localStorage.setItem(STORAGE_KEY, known)
  } catch {
    // 저장소를 못 써도 로그인에는 영향이 없다
  }
}
