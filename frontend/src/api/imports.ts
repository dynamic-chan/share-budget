import { request } from './client'
import type { TransactionType, Visibility } from './transactions'

/** 명세서 가져오기 (V2.0, D-35·D-36) — docs/API.md §4.x */

export type ImportRowStatus = 'READY' | 'DUPLICATE' | 'CANCELLED' | 'IMPORTED' | 'INVALID'

export interface ImportPreviewRow {
  rowNumber: number
  date: string | null
  title: string
  amount: number | null
  type: TransactionType
  status: ImportRowStatus
  message: string | null
  occurrence: number
  suggestedCategoryId: number | null
}

export interface ColumnMapping {
  headerRow: number
  date: number | null
  title: number | null
  amount: number | null
  withdrawal: number | null
  deposit: number | null
  status: number | null
  kind: number | null
}

export interface ImportPreview {
  fileName: string | null
  sheets: { index: number; name: string }[]
  sheet: number
  autoDetected: boolean
  mapping: ColumnMapping | null
  headerRow: number
  columns: { index: number; label: string }[]
  samples: string[][]
  rows: ImportPreviewRow[]
}

/** 직접 고른 열 (열 번호 0부터, headerRow -1 = 머리글 없음) */
export interface ImportOptions {
  sheet?: number
  headerRow?: number
  date?: number
  title?: number
  amount?: number
  withdrawal?: number
  deposit?: number
}

export interface ImportCommitRow {
  rowNumber: number
  transactionDate: string
  title: string
  amount: number
  type: TransactionType
  occurrence: number
  visibility: Visibility
  categoryId: number | null
}

export type ImportSource = 'FILE' | 'TEXT'

export interface ImportCommitBody {
  /** FILE = 명세서 파일(기본), TEXT = 결제 문자 (D-54) */
  source: ImportSource
  fileName: string | null
  paymentMethodId: number | null
  rows: ImportCommitRow[]
}

export interface ImportBatch {
  id: number
  source: ImportSource
  fileName: string | null
  rowCount: number
  remaining: number
  locked: number
  createdAt: string
  revertedAt: string | null
}

const base = (bookId: number) => `/books/${bookId}/imports`
/** 큰 파일을 읽거나 수백 건을 등록할 때를 위해 기본(15초)보다 길게 */
const SLOW = 60_000

export const MAX_IMPORT_ROWS = 500
export const MAX_IMPORT_BYTES = 5 * 1024 * 1024
export const MAX_IMPORT_TEXT = 20_000

export const importsApi = {
  preview: (bookId: number, file: File, options: ImportOptions = {}) => {
    const form = new FormData()
    form.append('file', file)
    return request<ImportPreview>({
      method: 'POST',
      url: `${base(bookId)}/preview`,
      data: form,
      params: options,
      // 기본 JSON 헤더를 덮어써야 FormData 그대로 보낸다 (경계값은 브라우저가 붙임)
      headers: { 'Content-Type': 'multipart/form-data' },
      timeout: SLOW,
    })
  },
  /** 결제 문자 붙여넣기 (D-54). 원문은 서버에 남지 않는다 */
  previewText: (bookId: number, text: string) =>
    request<ImportPreview>({ method: 'POST', url: `${base(bookId)}/text-preview`, data: { text }, timeout: SLOW }),
  commit: (bookId: number, body: ImportCommitBody) =>
    request<{ batchId: number; created: number; skipped: number }>({
      method: 'POST',
      url: base(bookId),
      data: body,
      timeout: SLOW,
    }),
  history: (bookId: number) => request<ImportBatch[]>({ method: 'GET', url: base(bookId) }),
  revert: (bookId: number, batchId: number) =>
    request<{ deleted: number; keptLocked: number }>({ method: 'DELETE', url: `${base(bookId)}/${batchId}` }),
}
