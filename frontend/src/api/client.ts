import axios, { type AxiosRequestConfig } from 'axios'
import { useAuthStore } from '@/stores/authStore'
// session ↔ client 는 서로를 참조하지만, 모두 함수 호출 시점에만 쓰므로 순환이 안전하다
import { refreshSession } from './session'
import type { ApiErrorBody, ApiResponse, FieldError } from './types'

declare module 'axios' {
  interface AxiosRequestConfig {
    /** true 면 401 을 받아도 토큰 재발급·재시도를 하지 않는다 (인증 API 자체) */
    skipAuthRefresh?: boolean
    /** 재발급 후 이미 한 번 재시도한 요청 */
    _retried?: boolean
  }
}

/**
 * 모든 API 호출은 이 클라이언트를 통한다.
 * - Access Token 은 메모리(Zustand)에서 꺼내 Authorization 헤더로 첨부
 * - Refresh Token 은 HttpOnly 쿠키라 JS 에서 접근하지 않음 (withCredentials 로 자동 전송)
 * - 401 이면 Refresh 쿠키로 재발급(single-flight) 후 원 요청을 한 번 재시도
 */
export const apiClient = axios.create({
  baseURL: import.meta.env.VITE_API_BASE_URL ?? '/api/v1',
  withCredentials: true,
  timeout: 15_000,
  headers: { 'Content-Type': 'application/json' },
})

apiClient.interceptors.request.use((config) => {
  const token = useAuthStore.getState().accessToken
  if (token) {
    config.headers.Authorization = `Bearer ${token}`
  }
  return config
})

/** 화면에서 다루기 쉬운 형태로 정규화한 API 오류 */
export class ApiError extends Error {
  readonly status: number
  readonly code: string
  readonly fieldErrors: FieldError[]

  constructor(status: number, code: string, message: string, fieldErrors: FieldError[] = []) {
    super(message)
    this.name = 'ApiError'
    this.status = status
    this.code = code
    this.fieldErrors = fieldErrors
  }

  get isClientError() {
    return this.status >= 400 && this.status < 500
  }

  /** 필드별 첫 번째 오류 메시지 { email: '...' } */
  get fieldErrorMap(): Record<string, string> {
    const map: Record<string, string> = {}
    for (const { field, message } of this.fieldErrors) {
      map[field] ??= message
    }
    return map
  }
}

export function toApiError(error: unknown): ApiError {
  if (error instanceof ApiError) return error

  if (axios.isAxiosError<ApiResponse<unknown>>(error)) {
    if (!error.response) {
      return new ApiError(0, 'NETWORK_ERROR', '서버에 연결할 수 없습니다. 네트워크 상태를 확인해 주세요.')
    }
    const body: ApiErrorBody | null | undefined = error.response.data?.error
    return new ApiError(
      error.response.status,
      body?.code ?? 'UNKNOWN_ERROR',
      body?.message ?? '요청을 처리하지 못했습니다.',
      body?.fieldErrors ?? [],
    )
  }

  return new ApiError(0, 'UNKNOWN_ERROR', '알 수 없는 오류가 발생했습니다.')
}

apiClient.interceptors.response.use(
  (response) => response,
  async (error: unknown) => {
    const apiError = toApiError(error)
    const config = axios.isAxiosError(error) ? error.config : undefined

    // 401: Access Token 만료. 403 EMAIL_NOT_VERIFIED: 인증 전에 받은 토큰일 수 있다(다른 탭에서 인증, D-50)
    // — 둘 다 재발급 후 한 번 재시도한다. 여전히 인증 전이면 새 사용자 정보로 인증 안내 화면이 열린다
    const retryable = apiError.status === 401 || apiError.code === 'EMAIL_NOT_VERIFIED'
    if (retryable && config && !config.skipAuthRefresh && !config._retried) {
      if (await refreshSession()) {
        config._retried = true
        return apiClient.request(config)
      }
    }
    return Promise.reject(apiError)
  },
)

/** 공통 응답에서 data 만 꺼내 반환한다. 실패 시 ApiError 를 던진다. */
export async function request<T>(config: AxiosRequestConfig): Promise<T> {
  const response = await apiClient.request<ApiResponse<T>>(config)
  return response.data.data
}
