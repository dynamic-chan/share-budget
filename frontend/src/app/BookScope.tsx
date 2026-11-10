import { useQuery } from '@tanstack/react-query'
import { Fragment, useEffect } from 'react'
import { Link, Outlet, useParams } from 'react-router'
import { booksApi } from '@/api/books'
import { toApiError } from '@/api/client'
import { Card } from '@/components/ui/Card'
import { EmptyState, ErrorState, LoadingState } from '@/components/ui/StateViews'
import { queryKeys } from '@/lib/queryKeys'
import { useBookStore } from '@/stores/bookStore'

/**
 * /books/:bookId 하위 화면의 공통 진입점.
 * 서버에서 접근 권한을 확인한 가계부만 하위 화면에 넘기고(useScopedBook), 현재 가계부로 선택한다.
 * 권한이 없거나 없는 가계부는 서버가 404 로 응답한다.
 */
export function BookScope() {
  const { bookId } = useParams()
  const id = Number(bookId)
  const valid = Number.isSafeInteger(id) && id > 0
  const currentBookId = useBookStore((s) => s.currentBookId)
  const setCurrentBookId = useBookStore((s) => s.setCurrentBookId)

  const book = useQuery({
    queryKey: queryKeys.books.detail(id),
    queryFn: () => booksApi.get(id),
    enabled: valid,
  })
  const notFound = !valid || (book.isError && toApiError(book.error).status === 404)

  useEffect(() => {
    if (book.data && book.data.id !== currentBookId) setCurrentBookId(book.data.id)
    if (notFound && currentBookId === id) setCurrentBookId(null)
  }, [book.data, notFound, currentBookId, id, setCurrentBookId])

  if (notFound) {
    return (
      <Card>
        <EmptyState
          title="가계부를 찾을 수 없어요"
          description="삭제되었거나 더 이상 참여하지 않는 가계부입니다."
          action={
            <Link to="/books" className="inline-flex h-11 items-center rounded-xl px-4 text-sm font-semibold ring-1 ring-line hover:bg-canvas">
              가계부 목록으로
            </Link>
          }
        />
      </Card>
    )
  }
  if (book.isPending) return <LoadingState lines={4} />
  if (book.isError) return <ErrorState message={toApiError(book.error).message} onRetry={() => void book.refetch()} />

  // 가계부가 바뀌면 하위 화면의 입력 상태를 초기화한다 (같은 화면에서 가계부만 전환하는 경우)
  return (
    <Fragment key={book.data.id}>
      <Outlet context={book.data} />
    </Fragment>
  )
}
