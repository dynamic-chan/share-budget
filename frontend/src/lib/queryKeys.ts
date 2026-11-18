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
    paymentMethods: (bookId: number) => ['books', bookId, 'payment-methods'] as const,
  },
  tx: {
    all: (bookId: number) => ['tx', bookId] as const,
    list: (bookId: number, filter: object) => ['tx', bookId, 'list', filter] as const,
    detail: (bookId: number, id: number) => ['tx', bookId, 'detail', id] as const,
    calendar: (bookId: number, month: string) => ['tx', bookId, 'calendar', month] as const,
  },
  /** 내 가져오기 기록 (거래 무효화와 별도) */
  imports: (bookId: number) => ['imports', bookId] as const,
  invitations: {
    received: () => ['invitations', 'received'] as const,
    preview: (code: string) => ['invitations', 'preview', code] as const,
  },
}
