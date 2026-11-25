import type { AuthResponse } from './auth'
import { request } from './client'

export interface UserResponse {
  id: number
  /** 확인된 이메일이 없는 간편 로그인 가입자는 null (D-38) */
  email: string | null
  nickname: string
  personalBookId: number | null
  /** false 면 간편 로그인 전용 계정 — 비밀번호 변경 대신 만들기, 탈퇴 시 비밀번호 확인 없음 */
  hasPassword: boolean
  createdAt: string
  /** 마지막으로 거래를 기록한 가계부 (없으면 null). 로그인했을 때 처음 열 가계부 (D-43) */
  lastUsedBookId: number | null
  /** 이메일 인증을 마쳤는지 (D-50). false 면 인증 안내 화면만 보여 준다 */
  emailVerified: boolean
  /** 이 시각까지 인증하지 않으면 계정이 삭제된다 (D-53). 인증했거나 이 기능 전에 가입한 계정은 null */
  emailVerificationDeadline: string | null
}

export type OAuthProviderId = 'kakao' | 'google'

/** 설정 > 로그인 수단 (D-37) */
export interface LoginMethods {
  hasPassword: boolean
  email: string | null
  providers: {
    provider: OAuthProviderId
    label: string
    /** 지금 연결할 수 있는 제공자인지 (서버에 키가 설정됨) */
    enabled: boolean
    linked: boolean
    email: string | null
    linkedAt: string | null
  }[]
}

export type Theme = 'SYSTEM' | 'LIGHT' | 'DARK'

export interface UserSettings {
  defaultBookId: number | null
  weekStartDay: number
  theme: Theme
  notifyNewTransaction: boolean
  notifyBudgetExceeded: boolean
  notifySettlement: boolean
}

export const usersApi = {
  me: () => request<UserResponse>({ method: 'GET', url: '/users/me' }),
  updateProfile: (body: { nickname: string }) => request<UserResponse>({ method: 'PATCH', url: '/users/me', data: body }),
  /** 성공 시 모든 기기에서 로그아웃되고 현재 기기에는 새 세션(AuthResponse)이 발급된다 */
  changePassword: (body: { currentPassword: string; newPassword: string }) =>
    request<AuthResponse>({ method: 'PATCH', url: '/users/me/password', data: body }),
  /** 간편 로그인 전용 계정의 비밀번호 만들기. 현재 기기에 새 세션이 발급된다 */
  createPassword: (body: { newPassword: string }) =>
    request<AuthResponse>({ method: 'POST', url: '/users/me/password', data: body }),
  /** 비밀번호가 없는 계정은 password 를 비워 보낸다 */
  withdraw: (body: { password?: string }) => request<null>({ method: 'DELETE', url: '/users/me', data: body }),
  loginMethods: () => request<LoginMethods>({ method: 'GET', url: '/users/me/social-accounts' }),
  /** 연결 시작: 흐름 쿠키를 받고, 돌려받은 제공자 주소로 페이지를 이동한다 */
  startLink: (provider: OAuthProviderId, next?: string) =>
    request<{ authorizationUrl: string }>({ method: 'POST', url: `/users/me/social-accounts/${provider}/link`, data: { next } }),
  unlink: (provider: OAuthProviderId) => request<null>({ method: 'DELETE', url: `/users/me/social-accounts/${provider}` }),
  settings: () => request<UserSettings>({ method: 'GET', url: '/users/me/settings' }),
  updateSettings: (body: Omit<UserSettings, 'defaultBookId'>) =>
    request<UserSettings>({ method: 'PATCH', url: '/users/me/settings', data: body }),
}
