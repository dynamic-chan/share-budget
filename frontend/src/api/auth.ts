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
  /** 이용약관·개인정보 수집·이용 동의 (필수, D-32) */
  agreedToTerms: boolean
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
  /** 비밀번호 재설정 메일 요청 (D-31). 가입 여부와 관계없이 성공으로 응답한다 */
  requestPasswordReset: (email: string) =>
    request<null>({ method: 'POST', url: '/auth/password-reset/request', data: { email }, skipAuthRefresh: true }),
  /** 메일 링크의 토큰으로 새 비밀번호 설정. 성공하면 모든 기기에서 로그아웃된다 */
  confirmPasswordReset: (body: { token: string; newPassword: string }) =>
    request<null>({ method: 'POST', url: '/auth/password-reset/confirm', data: body, skipAuthRefresh: true }),
}
