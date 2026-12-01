import type { PageResponse } from './types'
import { request } from './client'

export type TransactionType = 'INCOME' | 'EXPENSE'
export type Visibility = 'PRIVATE' | 'BOOK'
export type ShareType = 'EQUAL' | 'RATIO' | 'AMOUNT'
export type PaymentMethodKind = 'CASH' | 'CHECK_CARD' | 'CREDIT_CARD' | 'BANK_TRANSFER' | 'ETC'

export interface CategoryRef {
  id: number
  name: string
  icon: string | null
  /** 세부 항목이면 상위 색 */
  color: string | null
  /** 세부 항목(D-40)이면 상위 카테고리 */
  parentId?: number | null
  parentName?: string | null
}

export interface Category {
  id: number
  name: string
  icon: string | null
  color: string | null
  type: TransactionType
  sortOrder: number
  system: boolean
  /** 세부 항목이면 상위 카테고리 id */
  parentId: number | null
  /** 이 가계부에서 숨긴 기본 카테고리(또는 그 세부 항목) — 고르기 목록에서만 뺀다 */
  hidden: boolean
}

export interface PaymentMethod {
  id: number
  kind: PaymentMethodKind
  name: string
  sortOrder: number
  system: boolean
}

export interface TransactionShare {
  userId: number
  nickname: string
  ratio: number | null
  amount: number
}

export interface Transaction {
  id: number
  bookId: number
  type: TransactionType
  visibility: Visibility
  title: string
  amount: number
  transactionDate: string
  category: CategoryRef | null
  paymentMethod: { id: number; name: string; kind: PaymentMethodKind } | null
  payer: { userId: number; nickname: string }
  author: { userId: number; nickname: string }
  shareType: ShareType | null
  shares: TransactionShare[]
  memo: string | null
  locked: boolean
  editable: boolean
  /** 명세서·문자에서 가져온 거래 */
  imported: boolean
  version: number
  createdAt: string
  updatedAt: string
}

export interface TransactionListItem {
  id: number
  type: TransactionType
  visibility: Visibility
  title: string
  amount: number
  transactionDate: string
  category: CategoryRef | null
  payerNickname: string
  paymentMethodName: string | null
  mine: boolean
  locked: boolean
  imported: boolean
}

export interface TransactionFilter {
  from?: string
  to?: string
  type?: TransactionType
  visibility?: Visibility
  categoryIds?: number[]
  memberId?: number
  keyword?: string
}

export interface SaveTransactionBody {
  type: TransactionType
  visibility?: Visibility
  title: string
  amount: number
  transactionDate: string
  categoryId?: number | null
  paymentMethodId?: number | null
  payerId?: number | null
  shareType?: ShareType | null
  shares?: { userId: number; ratio?: number; amount?: number }[]
  memo?: string | null
  version?: number
}

export interface DailySum {
  date: string
  income: number
  expense: number
}

export interface CalendarData {
  month: string
  days: DailySum[]
  income: number
  expense: number
  net: number
  /** 위 합계에 들어간 내 ‘나만 보기’ 거래 (공유 가계부만, 통계·홈에는 기본으로 빠짐) */
  privateIncome: number
  privateExpense: number
}

const base = (bookId: number) => `/books/${bookId}`

/** 목록 조건에 맞는 거래의 건수·합계 */
export interface ListTotals {
  count: number
  income: number
  expense: number
}

export const transactionsApi = {
  totals: (bookId: number, filter: TransactionFilter) =>
    request<ListTotals>({
      method: 'GET',
      url: `${base(bookId)}/transactions/totals`,
      params: filter,
      paramsSerializer: { indexes: null },
    }),
  list: (bookId: number, filter: TransactionFilter, page: number, size = 30) =>
    request<PageResponse<TransactionListItem>>({
      method: 'GET',
      url: `${base(bookId)}/transactions`,
      params: { ...filter, page, size },
      // categoryIds=1&categoryIds=2 형식
      paramsSerializer: { indexes: null },
    }),
  get: (bookId: number, id: number) => request<Transaction>({ method: 'GET', url: `${base(bookId)}/transactions/${id}` }),
  create: (bookId: number, body: SaveTransactionBody) =>
    request<Transaction>({ method: 'POST', url: `${base(bookId)}/transactions`, data: body }),
  update: (bookId: number, id: number, body: SaveTransactionBody) =>
    request<Transaction>({ method: 'PUT', url: `${base(bookId)}/transactions/${id}`, data: body }),
  remove: (bookId: number, id: number) => request<null>({ method: 'DELETE', url: `${base(bookId)}/transactions/${id}` }),
  /** 공개 범위 일괄 변경 (D-46, 공유 가계부·내가 쓴 미정산 거래만, 최대 100건) */
  changeVisibility: (bookId: number, transactionIds: number[], visibility: Visibility) =>
    request<{ changed: number; unchanged: number }>({
      method: 'PATCH',
      url: `${base(bookId)}/transactions/visibility`,
      data: { transactionIds, visibility },
    }),
  /** includeMyPrivate=false 면 공유 가계부에서 공유 거래만 합산 (개인 가계부는 무관, D-42) */
  calendar: (bookId: number, month: string, includeMyPrivate: boolean) =>
    request<CalendarData>({ method: 'GET', url: `${base(bookId)}/calendar`, params: { month, includeMyPrivate } }),
}

export const referenceApi = {
  categories: (bookId: number) => request<Category[]>({ method: 'GET', url: `${base(bookId)}/categories` }),
  paymentMethods: (bookId: number) => request<PaymentMethod[]>({ method: 'GET', url: `${base(bookId)}/payment-methods` }),
}
