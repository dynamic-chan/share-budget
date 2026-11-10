import type { AuthResponse } from './auth'
import { request } from './client'

export interface UserResponse {
  id: number
  email: string
  nickname: string
  personalBookId: number | null
  createdAt: string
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
  withdraw: (body: { password: string }) => request<null>({ method: 'DELETE', url: '/users/me', data: body }),
  settings: () => request<UserSettings>({ method: 'GET', url: '/users/me/settings' }),
  updateSettings: (body: Omit<UserSettings, 'defaultBookId'>) =>
    request<UserSettings>({ method: 'PATCH', url: '/users/me/settings', data: body }),
}
