import { request } from './client'
import type { UserResponse } from './users'

export interface AuthResponse {
  accessToken: string
  tokenType: 'Bearer'
  /** Access Token 유효 시간(초) */
  expiresIn: number
  user: UserResponse
}

export interface SignupBody {
  email: string
  password: string
  nickname: string
}

/** 인증 API 는 401 이어도 토큰 재발급을 시도하지 않는다 (skipAuthRefresh) */
export const authApi = {
  signup: (body: SignupBody) =>
    request<AuthResponse>({ method: 'POST', url: '/auth/signup', data: body, skipAuthRefresh: true }),
  login: (body: { email: string; password: string }) =>
    request<AuthResponse>({ method: 'POST', url: '/auth/login', data: body, skipAuthRefresh: true }),
  refresh: () => request<AuthResponse>({ method: 'POST', url: '/auth/refresh', skipAuthRefresh: true }),
  logout: () => request<null>({ method: 'POST', url: '/auth/logout', skipAuthRefresh: true }),
  emailAvailability: (email: string) =>
    request<{ email: string; available: boolean }>({
      method: 'GET',
      url: '/auth/email-availability',
      params: { email },
      skipAuthRefresh: true,
    }),
}
