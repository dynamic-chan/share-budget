import { request } from './client'
import type { ShareType } from './transactions'
import type { PageResponse } from './types'

// ---------------------------------------------------------------- 예산

/** 최상위 카테고리 예산의 세부 항목별 사용액 (상위로만 기록한 금액은 name = "세부 미지정", categoryId = 상위) */
export interface BudgetSpentPart {
  categoryId: number
  name: string
  spent: number
  count: number
}

export interface BudgetItem {
  budgetId: number
  categoryId: number | null
  /** 세부 항목 예산이면 상위 카테고리 */
  parentId: number | null
  categoryName: string | null
  color: string | null
  /** 구성원별 예산 (공유 가계부, 부담액 기준, D-41) */
  memberId: number | null
  memberName: string | null
  amount: number
  spent: number
  remaining: number
  /** 예산 0원이면 null */
  usageRate: number | null
  exceeded: boolean
  breakdown: BudgetSpentPart[]
}

export interface BudgetData {
  month: string
  /** 적용 중인 예산을 정한 달 (없으면 null). month 와 다르면 이전 달 예산을 이어받는 중 */
  sourceMonth: string | null
  inherited: boolean
  total: BudgetItem | null
  categories: BudgetItem[]
  members: BudgetItem[]
  totalSpent: number
}

export interface SaveBudgetBody {
  month: string
  total: number | null
  categories: { categoryId: number; amount: number }[]
  members: { userId: number; amount: number }[]
}

export const budgetsApi = {
  get: (bookId: number, month: string) => request<BudgetData>({ method: 'GET', url: `/books/${bookId}/budgets`, params: { month } }),
  save: (bookId: number, body: SaveBudgetBody) => request<BudgetData>({ method: 'PUT', url: `/books/${bookId}/budgets`, data: body }),
  copy: (bookId: number, from: string, to: string) =>
    request<BudgetData>({ method: 'POST', url: `/books/${bookId}/budgets/copy`, params: { from, to } }),
  /** 이 달에 직접 정한 예산을 지우고 이전 예산을 다시 이어받는다 */
  reset: (bookId: number, month: string) =>
    request<BudgetData>({ method: 'DELETE', url: `/books/${bookId}/budgets`, params: { month } }),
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
    /** hidden 이면 null — 취소 뒤 "나만 보기"로 바뀌었거나 삭제되어 지금은 볼 수 없는 거래 (D-48) */
    title: string | null
    amount: number
    transactionDate: string
    payerId: number
    payerNickname: string
    categoryName: string | null
    shareType: ShareType
    shares: { userId: number; nickname: string; ratio: number | null; amount: number }[]
    hidden: boolean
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
