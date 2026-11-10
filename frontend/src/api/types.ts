/** 백엔드 공통 응답 형식 (docs/API.md §1) */
export interface ApiResponse<T> {
  success: boolean
  data: T
  error: ApiErrorBody | null
}

export interface ApiErrorBody {
  code: string
  message: string
  fieldErrors: FieldError[]
}

export interface FieldError {
  field: string
  message: string
}

export interface PageResponse<T> {
  content: T[]
  page: number
  size: number
  totalElements: number
  totalPages: number
  hasNext: boolean
}
