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
  color: string | null
}

export interface Category extends CategoryRef {
  type: TransactionType
  sortOrder: number
  system: boolean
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
  /** 위 합계에 들어간 내 ‘나만 보기’ 거래 (공유 가계부만, 통계·홈에는 빠짐) */
  privateIncome: number
  privateExpense: number
}

/** 개인 가계부로 옮긴 결과. uncategorized = 같은 이름 카테고리가 없어 미분류가 된 건수 */
export interface MoveResult {
  personalBookId: number
  moved: number
  uncategorized: number
}

const base = (bookId: number) => `/books/${bookId}`

export const transactionsApi = {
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
  calendar: (bookId: number, month: string) =>
    request<CalendarData>({ method: 'GET', url: `${base(bookId)}/calendar`, params: { month } }),
  /** 이 공유 가계부에 남은 내 나만 보기 거래 건수 (D-34 정리 안내) */
  privateSummary: (bookId: number) =>
    request<{ count: number }>({ method: 'GET', url: `${base(bookId)}/transactions/private-summary` }),
  /** 나만 보기 거래 한 건을 개인 가계부로 옮긴다 — 응답은 개인 가계부에 새로 생긴 거래 */
  moveToPersonal: (bookId: number, id: number) =>
    request<Transaction>({ method: 'POST', url: `${base(bookId)}/transactions/${id}/move-to-personal` }),
  /** 이 공유 가계부의 내 나만 보기 거래를 모두 개인 가계부로 옮긴다 */
  moveAllToPersonal: (bookId: number) =>
    request<MoveResult>({ method: 'POST', url: `${base(bookId)}/transactions/move-to-personal` }),
}

export const referenceApi = {
  categories: (bookId: number) => request<Category[]>({ method: 'GET', url: `${base(bookId)}/categories` }),
  paymentMethods: (bookId: number) => request<PaymentMethod[]>({ method: 'GET', url: `${base(bookId)}/payment-methods` }),
}
