import { request } from './client'
import type { ShareType } from './transactions'
import type { PageResponse } from './types'

// ---------------------------------------------------------------- 예산

export interface BudgetItem {
  budgetId: number
  categoryId: number | null
  categoryName: string | null
  color: string | null
  amount: number
  spent: number
  remaining: number
  /** 예산 0원이면 null */
  usageRate: number | null
  exceeded: boolean
}

export interface BudgetData {
  month: string
  total: BudgetItem | null
  categories: BudgetItem[]
  totalSpent: number
}

export interface SaveBudgetBody {
  month: string
  total: number | null
  categories: { categoryId: number; amount: number }[]
}

export const budgetsApi = {
  get: (bookId: number, month: string) => request<BudgetData>({ method: 'GET', url: `/books/${bookId}/budgets`, params: { month } }),
  save: (bookId: number, body: SaveBudgetBody) => request<BudgetData>({ method: 'PUT', url: `/books/${bookId}/budgets`, data: body }),
  copy: (bookId: number, from: string, to: string) =>
    request<BudgetData>({ method: 'POST', url: `/books/${bookId}/budgets/copy`, params: { from, to } }),
}

// ---------------------------------------------------------------- 정산

export type SettlementStatus = 'REQUESTED' | 'COMPLETED' | 'CANCELED'

export interface MemberLine {
  userId: number
  nickname: string
  paid: number
  burden: number
  /** 양수 = 받을 돈, 음수 = 보낼 돈 */
  balance: number
}

export interface TransferLine {
  fromUserId: number
  fromNickname: string
  toUserId: number
  toNickname: string
  amount: number
}

export interface SettlementPreview {
  from: string
  to: string
  totalAmount: number
  transactionCount: number
  members: MemberLine[]
  transfers: TransferLine[]
}

export interface SettlementSummary {
  id: number
  from: string
  to: string
  status: SettlementStatus
  totalAmount: number
  requesterNickname: string
  createdAt: string
  completedAt: string | null
  canceledAt: string | null
}

export interface SettlementDetail {
  id: number
  bookId: number
  from: string
  to: string
  status: SettlementStatus
  totalAmount: number
  requesterId: number
  requesterNickname: string
  previousSettlementId: number | null
  createdAt: string
  completedAt: string | null
  canceledAt: string | null
  cancelReason: string | null
  canManage: boolean
  members: MemberLine[]
  transfers: TransferLine[]
  transactions: {
    transactionId: number
    title: string
    amount: number
    transactionDate: string
    payerId: number
    payerNickname: string
    categoryName: string | null
    shareType: ShareType
    shares: { userId: number; nickname: string; ratio: number | null; amount: number }[]
  }[]
}

const base = (bookId: number) => `/books/${bookId}/settlements`

export const settlementsApi = {
  preview: (bookId: number, from: string, to: string) =>
    request<SettlementPreview>({ method: 'GET', url: `${base(bookId)}/preview`, params: { from, to } }),
  create: (bookId: number, body: { from: string; to: string; previousSettlementId?: number | null }) =>
    request<SettlementDetail>({ method: 'POST', url: base(bookId), data: body }),
  list: (bookId: number, page = 0) => request<PageResponse<SettlementSummary>>({ method: 'GET', url: base(bookId), params: { page } }),
  get: (bookId: number, id: number) => request<SettlementDetail>({ method: 'GET', url: `${base(bookId)}/${id}` }),
  complete: (bookId: number, id: number) => request<SettlementDetail>({ method: 'POST', url: `${base(bookId)}/${id}/complete` }),
  cancel: (bookId: number, id: number, reason: string) =>
    request<SettlementDetail>({ method: 'POST', url: `${base(bookId)}/${id}/cancel`, data: { reason } }),
}

export const SETTLEMENT_STATUS_LABEL: Record<SettlementStatus, string> = {
  REQUESTED: '정산 중',
  COMPLETED: '완료',
  CANCELED: '취소됨',
}
