/**
 * TanStack Query 키.
 * - 가계부 관련 변경 후에는 queryKeys.books.all 로 한 번에 무효화
 * - 거래 변경 후에는 queryKeys.tx.all(bookId) 로 목록·상세·달력을 함께 무효화
 */
export const queryKeys = {
  books: {
    all: ['books'] as const,
    list: () => ['books', 'list'] as const,
    detail: (bookId: number) => ['books', 'detail', bookId] as const,
    members: (bookId: number) => ['books', bookId, 'members'] as const,
    invitations: (bookId: number) => ['books', bookId, 'invitations'] as const,
    categories: (bookId: number) => ['books', bookId, 'categories'] as const,
    /** 카테고리별 거래 수 (내가 볼 수 있는 거래만) — 거래 변경 시 tx 와 별도로 무효화 */
    categoryUsage: (bookId: number) => ['books', bookId, 'categories', 'usage'] as const,
    paymentMethods: (bookId: number) => ['books', bookId, 'payment-methods'] as const,
  },
  tx: {
    all: (bookId: number) => ['tx', bookId] as const,
    list: (bookId: number, filter: object) => ['tx', bookId, 'list', filter] as const,
    totals: (bookId: number, filter: object) => ['tx', bookId, 'totals', filter] as const,
    detail: (bookId: number, id: number) => ['tx', bookId, 'detail', id] as const,
    calendar: (bookId: number, month: string, includeMyPrivate: boolean) => ['tx', bookId, 'calendar', month, includeMyPrivate] as const,
  },
  /** 한 달 예산 (거래 변경 시 ['budgets', bookId] 로 무효화) */
  budget: (bookId: number, month: string) => ['budgets', bookId, month] as const,
  /** 내 가져오기 기록 (거래 무효화와 별도) */
  imports: (bookId: number) => ['imports', bookId] as const,
  invitations: {
    received: () => ['invitations', 'received'] as const,
    preview: (code: string) => ['invitations', 'preview', code] as const,
  },
}
