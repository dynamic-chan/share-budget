import { queryClient } from '@/app/queryClient'
import { useAuthStore } from '@/stores/authStore'
import { useBookStore } from '@/stores/bookStore'
import type { AuthResponse } from './auth'
import { authApi } from './auth'
import { toApiError } from './client'

/**
 * 로그인·회원가입·재발급·비밀번호 변경 응답을 상태에 반영한다.
 * 열려 있는 가계부가 없으면(로그인 직후) 마지막으로 거래를 기록한 가계부, 기록이 없으면 개인 가계부로 연다 (D-43).
 */
export function applySession(auth: AuthResponse) {
  useAuthStore.getState().setSession(auth.accessToken, auth.user)
  const books = useBookStore.getState()
  const first = auth.user.lastUsedBookId ?? auth.user.personalBookId
  if (books.currentBookId == null && first != null) {
    books.setCurrentBookId(first)
  }
}

/** 로그아웃·세션 만료 시: 토큰·사용자·선택 가계부·서버 상태 캐시를 모두 비운다 (다른 사용자 데이터 잔존 방지). */
export function clearSession() {
  useAuthStore.getState().clear()
  useBookStore.getState().setCurrentBookId(null)
  queryClient.clear()
}

const sleep = (ms: number) => new Promise((resolve) => setTimeout(resolve, ms))

async function refreshOnce(): Promise<boolean> {
  for (let attempt = 0; attempt < 2; attempt++) {
    try {
      applySession(await authApi.refresh())
      return true
    } catch (e) {
      // 다른 탭이 방금 토큰을 회전시킨 경우: 브라우저에 새 쿠키가 들어올 때까지 잠깐 기다렸다 한 번 더
      if (toApiError(e).code === 'REFRESH_TOKEN_ROTATED' && attempt === 0) {
        await sleep(400)
        continue
      }
      break
    }
  }
  clearSession()
  return false
}

let inFlight: Promise<boolean> | null = null

/**
 * Refresh 쿠키로 세션을 갱신한다. 동시에 여러 요청이 401 을 받아도 재발급은 한 번만 일어난다(single-flight).
 * Refresh Token 은 1회용이라 중복 호출하면 재사용으로 판정되기 때문이다.
 */
export function refreshSession(): Promise<boolean> {
  inFlight ??= refreshOnce().finally(() => {
    inFlight = null
  })
  return inFlight
}

/** 앱 시작 시 한 번: 새로고침 후에도 로그인 상태를 복구한다. */
export function restoreSession(): Promise<boolean> {
  if (useAuthStore.getState().status !== 'unknown') {
    return Promise.resolve(useAuthStore.getState().status === 'authenticated')
  }
  return refreshSession()
}

export async function logout() {
  try {
    await authApi.logout()
  } finally {
    clearSession()
  }
}
