import type { BookType } from './books'
import { request } from './client'
import type { TransactionType, Visibility } from './transactions'

export interface Totals {
  income: number
  expense: number
  net: number
}

export interface MonthlyStats {
  month: string
  current: Totals
  previous: Totals
  incomeDiff: number
  expenseDiff: number
  /** 전월이 0 이면 null */
  incomeRate: number | null
  expenseRate: number | null
}

export interface CategoryStat {
  categoryId: number | null
  name: string
  color: string | null
  amount: number
  ratio: number
  count: number
  /** 세부 항목별 내역 (D-40). ratio 는 상위 금액 대비. 상위로만 기록한 금액은 '세부 미지정' */
  children?: CategoryStat[]
}

export interface CategoryStats {
  month: string
  type: TransactionType
  total: number
  categories: CategoryStat[]
}

export interface MemberStat {
  userId: number
  nickname: string
  paid: number
  burden: number
  balance: number
}

export interface YearlyStats {
  year: number
  months: { month: number; income: number; expense: number }[]
  total: Totals
}

export interface Dashboard {
  month: string
  personal: {
    bookId: number
    name: string
    income: number
    expense: number
    net: number
    topCategories: CategoryStat[]
  } | null
  sharedBooks: {
    bookId: number
    name: string
    color: string | null
    memberCount: number
    income: number
    expense: number
    net: number
    myPaid: number
    myBurden: number
    /** 위 합계에 들어가지 않은 내 ‘나만 보기’ 거래 (본인에게만. ‘내 나만 보기 포함’을 켜면 화면에서 더한다, D-42) */
    myPrivateIncome: number
    myPrivateExpense: number
  }[]
  recentTransactions: {
    id: number
    bookId: number
    bookName: string
    type: TransactionType
    visibility: Visibility
    title: string
    amount: number
    transactionDate: string
    categoryName: string | null
  }[]
}

const base = (bookId: number) => `/books/${bookId}/stats`

export const statsApi = {
  /** includeMyPrivate = 내 나만 보기 거래 포함 (D-42, 공유 가계부에서만 차이가 난다) */
  monthly: (bookId: number, month: string, includeMyPrivate = false) =>
    request<MonthlyStats>({ method: 'GET', url: `${base(bookId)}/monthly`, params: { month, includeMyPrivate } }),
  categories: (bookId: number, month: string, type: TransactionType, includeMyPrivate = false) =>
    request<CategoryStats>({ method: 'GET', url: `${base(bookId)}/categories`, params: { month, type, includeMyPrivate } }),
  members: (bookId: number, month: string) =>
    request<{ month: string; members: MemberStat[] }>({ method: 'GET', url: `${base(bookId)}/members`, params: { month } }),
  yearly: (bookId: number, year: number, includeMyPrivate = false) =>
    request<YearlyStats>({ method: 'GET', url: `${base(bookId)}/yearly`, params: { year, includeMyPrivate } }),
  /** bookType 을 주면 최근 거래를 그 유형의 가계부로만 좁힌다 (D-44) */
  dashboard: (month: string, bookType?: BookType) =>
    request<Dashboard>({ method: 'GET', url: '/dashboard', params: { month, bookType } }),
}
