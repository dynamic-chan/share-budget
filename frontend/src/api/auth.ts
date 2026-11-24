import { apiClient, request } from './client'
import type { OAuthProviderId, UserResponse } from './users'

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
  /** 만 14세 이상 확인 (필수, D-51) */
  atLeast14: boolean
}

/** 간편 로그인 가입 화면 정보 (가입 티켓 쿠키 기준, D-37) */
export interface OAuthSignupInfo {
  provider: OAuthProviderId
  label: string
  /** 제공자가 확인한 이메일. 없으면 이메일 없이 가입 (D-38) */
  email: string | null
  nickname: string | null
  next: string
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
  /** 메일 링크의 토큰으로 이메일 인증 (D-50). 로그인하지 않은 브라우저에서도 호출할 수 있다 */
  confirmEmailVerification: (token: string) =>
    request<null>({ method: 'POST', url: '/auth/email-verification/confirm', data: { token }, skipAuthRefresh: true }),
  /** 인증 메일 다시 보내기 (로그인 필요). 60초 간격·시간당 5회를 넘으면 429 */
  resendEmailVerification: () => request<null>({ method: 'POST', url: '/auth/email-verification/resend' }),

  /** 키가 설정된 간편 로그인 제공자 */
  oauthProviders: () =>
    request<{ provider: OAuthProviderId; label: string }[]>({ method: 'GET', url: '/auth/oauth/providers', skipAuthRefresh: true }),
  oauthSignupInfo: () => request<OAuthSignupInfo>({ method: 'GET', url: '/auth/oauth/signup', skipAuthRefresh: true }),
  oauthSignup: (body: { nickname: string; agreedToTerms: boolean; atLeast14: boolean }) =>
    request<AuthResponse>({ method: 'POST', url: '/auth/oauth/signup', data: body, skipAuthRefresh: true }),
}

/**
 * 간편 로그인 시작 주소. API 호출이 아니라 페이지 이동으로 연다 (서버가 제공자 동의 화면으로 302).
 * 끝나면 서버가 /oauth/result 로 돌려보낸다.
 */
export function oauthAuthorizeUrl(provider: OAuthProviderId, next?: string | null, options?: { chooseAccount?: boolean }) {
  const base = apiClient.defaults.baseURL ?? '/api/v1'
  const query = new URLSearchParams()
  if (next) query.set('next', next)
  // 서버는 이 기기에서 로그인했던 구글 계정으로 바로 보낸다. 다른 계정으로 들어가려면 계정 선택 화면을 요청한다
  if (options?.chooseAccount) query.set('account', 'choose')
  const search = query.toString()
  return `${base}/auth/oauth/${provider}/authorize${search ? `?${search}` : ''}`
}
