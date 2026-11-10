import { create } from 'zustand'
import type { UserResponse } from '@/api/users'

/**
 * unknown: 앱 시작 직후 세션 복구 중 / authenticated: 로그인 / anonymous: 비로그인
 */
export type AuthStatus = 'unknown' | 'authenticated' | 'anonymous'

interface AuthState {
  status: AuthStatus
  /** 메모리에만 보관한다(localStorage 저장 금지, D-20). 새로고침 시 /auth/refresh 로 복구 */
  accessToken: string | null
  user: UserResponse | null
  setSession: (accessToken: string, user: UserResponse) => void
  setUser: (user: UserResponse) => void
  clear: () => void
}

export const useAuthStore = create<AuthState>()((set) => ({
  status: 'unknown',
  accessToken: null,
  user: null,
  setSession: (accessToken, user) => set({ status: 'authenticated', accessToken, user }),
  setUser: (user) => set({ user }),
  clear: () => set({ status: 'anonymous', accessToken: null, user: null }),
}))
