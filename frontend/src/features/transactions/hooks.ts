import { useQuery, useQueryClient } from '@tanstack/react-query'
import { booksApi } from '@/api/books'
import { referenceApi, transactionsApi } from '@/api/transactions'
import { queryKeys } from '@/lib/queryKeys'

const REFERENCE_STALE = 5 * 60_000

export function useCategories(bookId: number) {
  return useQuery({
    queryKey: queryKeys.books.categories(bookId),
    queryFn: () => referenceApi.categories(bookId),
    staleTime: REFERENCE_STALE,
  })
}

export function usePaymentMethods(bookId: number) {
  return useQuery({
    queryKey: queryKeys.books.paymentMethods(bookId),
    queryFn: () => referenceApi.paymentMethods(bookId),
    staleTime: REFERENCE_STALE,
  })
}

/** 공유 가계부에서만 필요 (결제자·부담자 선택, 구성원 필터) */
export function useMembers(bookId: number, enabled = true) {
  return useQuery({
    queryKey: queryKeys.books.members(bookId),
    queryFn: () => booksApi.members(bookId),
    enabled,
  })
}

export function useCalendar(bookId: number, month: string, enabled = true) {
  return useQuery({
    queryKey: queryKeys.tx.calendar(bookId, month),
    queryFn: () => transactionsApi.calendar(bookId, month),
    enabled,
  })
}

/** 이 공유 가계부에 남은 내 나만 보기 거래 건수 (D-34 정리 안내). 개인 가계부에서는 부르지 않는다 */
export function usePrivateSummary(bookId: number, enabled: boolean) {
  return useQuery({
    queryKey: queryKeys.tx.privateSummary(bookId),
    queryFn: () => transactionsApi.privateSummary(bookId),
    enabled,
  })
}

/** 거래 등록·수정·삭제 후 목록·상세·달력과 통계·대시보드를 함께 갱신 */
export function useInvalidateTransactions(bookId: number) {
  const queryClient = useQueryClient()
  return () =>
    Promise.all([
      queryClient.invalidateQueries({ queryKey: queryKeys.tx.all(bookId) }),
      queryClient.invalidateQueries({ queryKey: ['stats', bookId] }),
      queryClient.invalidateQueries({ queryKey: ['dashboard'] }),
      queryClient.invalidateQueries({ queryKey: ['budgets', bookId] }),
      queryClient.invalidateQueries({ queryKey: ['settlements', bookId] }),
    ])
}
