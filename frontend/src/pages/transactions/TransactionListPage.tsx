import { useInfiniteQuery } from '@tanstack/react-query'
import { useMemo, useState, type FormEvent } from 'react'
import { useSearchParams } from 'react-router'
import { toApiError } from '@/api/client'
import { transactionsApi, type TransactionFilter, type TransactionListItem, type TransactionType, type Visibility } from '@/api/transactions'
import { PageHeader } from '@/components/layout/PageHeader'
import { Amount } from '@/components/ui/Amount'
import { Button, ButtonLink } from '@/components/ui/Button'
import { Card } from '@/components/ui/Card'
import { Icon } from '@/components/ui/Icon'
import { MonthNavigator } from '@/components/ui/MonthNavigator'
import { SegmentedControl } from '@/components/ui/SegmentedControl'
import { EmptyState, ErrorState, LoadingState } from '@/components/ui/StateViews'
import { useScopedBook } from '@/features/books/hooks'
import { useCalendar, useCategories, useMembers, usePrivateSummary } from '@/features/transactions/hooks'
import { PrivateCleanupBanner } from '@/features/transactions/PrivateCleanup'
import { TransactionRow } from '@/features/transactions/TransactionRow'
import { formatDay, isValidMonth, monthRange, thisMonth } from '@/lib/date'
import { queryKeys } from '@/lib/queryKeys'

type TypeFilter = 'ALL' | TransactionType
const TYPE_OPTIONS = [
  { value: 'ALL', label: '전체' },
  { value: 'EXPENSE', label: '지출' },
  { value: 'INCOME', label: '수입' },
] as const

/** 거래 목록 (/books/:bookId/transactions?month=YYYY-MM) — 필터 상태는 URL 에 둔다 */
export function TransactionListPage() {
  const book = useScopedBook()
  const shared = book.type === 'SHARED'
  const [params, setParams] = useSearchParams()
  const month = isValidMonth(params.get('month')) ? params.get('month')! : thisMonth()
  const type = (params.get('type') as TypeFilter | null) ?? 'ALL'
  const keyword = params.get('q') ?? ''
  const categoryId = params.get('category') ? Number(params.get('category')) : undefined
  const memberId = params.get('member') ? Number(params.get('member')) : undefined
  const visibility = (params.get('visibility') as Visibility | null) ?? undefined

  const update = (changes: Record<string, string | undefined>) => {
    const next = new URLSearchParams(params)
    Object.entries(changes).forEach(([k, v]) => (v ? next.set(k, v) : next.delete(k)))
    setParams(next, { replace: true })
  }

  const filter: TransactionFilter = useMemo(
    () => ({
      ...monthRange(month),
      type: type === 'ALL' ? undefined : type,
      keyword: keyword || undefined,
      categoryIds: categoryId ? [categoryId] : undefined,
      memberId,
      visibility,
    }),
    [month, type, keyword, categoryId, memberId, visibility],
  )

  const list = useInfiniteQuery({
    queryKey: queryKeys.tx.list(book.id, filter),
    queryFn: ({ pageParam }) => transactionsApi.list(book.id, filter, pageParam),
    initialPageParam: 0,
    getNextPageParam: (last) => (last.hasNext ? last.page + 1 : undefined),
  })
  const calendar = useCalendar(book.id, month)
  const items = list.data?.pages.flatMap((p) => p.content) ?? []
  const groups = groupByDate(items)
  const dayTotals = new Map(calendar.data?.days.map((d) => [d.date, d]) ?? [])
  const filtered = type !== 'ALL' || !!keyword || !!categoryId || !!memberId || !!visibility

  return (
    <>
      <PageHeader
        title="거래 내역"
        action={
          <div className="hidden lg:block">
            <ButtonLink to={`/books/${book.id}/transactions/new`}>
              <Icon name="plus" size={18} />거래 등록
            </ButtonLink>
          </div>
        }
      />

      <PrivateCleanupBanner bookId={book.id} shared={shared} />

      <div className="mb-4 flex flex-wrap items-center justify-between gap-3">
        <MonthNavigator month={month} onChange={(m) => update({ month: m })} />
        {calendar.data && (
          <div className="flex gap-4 text-sm">
            <span>수입 <Amount value={calendar.data.income} type="INCOME" /></span>
            <span>지출 <Amount value={calendar.data.expense} type="EXPENSE" /></span>
          </div>
        )}
      </div>

      <Filters
        bookId={book.id}
        shared={shared}
        type={type}
        keyword={keyword}
        categoryId={categoryId}
        memberId={memberId}
        visibility={visibility}
        onChange={update}
      />

      <Card className="mt-4 p-3 sm:p-4">
        {list.isPending && <LoadingState lines={5} />}
        {list.isError && <ErrorState message={toApiError(list.error).message} onRetry={() => void list.refetch()} />}
        {list.isSuccess && items.length === 0 && (
          <EmptyState
            title={filtered ? '조건에 맞는 거래가 없어요' : '이번 달 거래가 없어요'}
            description={filtered ? '필터를 바꿔 보세요.' : '첫 거래를 기록해 보세요.'}
            action={
              !filtered && (
                <ButtonLink to={`/books/${book.id}/transactions/new`}>거래 등록</ButtonLink>
              )
            }
          />
        )}

        {groups.map(([date, rows]) => {
          const total = dayTotals.get(date)
          return (
            <section key={date} className="mb-2 last:mb-0">
              <header className="flex items-center justify-between px-2 pt-2 pb-1 text-xs font-semibold text-ink-muted">
                <span>{formatDay(date)}</span>
                {total && !filtered && (
                  <span className="flex gap-2">
                    {total.income > 0 && <Amount value={total.income} type="INCOME" className="font-medium" />}
                    {total.expense > 0 && <Amount value={total.expense} type="EXPENSE" className="font-medium" />}
                  </span>
                )}
              </header>
              {rows.map((item) => (
                <TransactionRow key={item.id} bookId={book.id} item={item} shared={shared} />
              ))}
            </section>
          )
        })}

        {list.hasNextPage && (
          <div className="mt-2 flex justify-center">
            <Button variant="ghost" onClick={() => void list.fetchNextPage()} disabled={list.isFetchingNextPage}>
              {list.isFetchingNextPage ? '불러오는 중…' : '더 보기'}
            </Button>
          </div>
        )}
      </Card>
    </>
  )
}

function groupByDate(items: TransactionListItem[]): [string, TransactionListItem[]][] {
  const map = new Map<string, TransactionListItem[]>()
  for (const item of items) {
    const list = map.get(item.transactionDate) ?? []
    list.push(item)
    map.set(item.transactionDate, list)
  }
  return [...map.entries()]
}

function Filters({
  bookId,
  shared,
  type,
  keyword,
  categoryId,
  memberId,
  visibility,
  onChange,
}: {
  bookId: number
  shared: boolean
  type: TypeFilter
  keyword: string
  categoryId?: number
  memberId?: number
  visibility?: Visibility
  onChange: (changes: Record<string, string | undefined>) => void
}) {
  const categories = useCategories(bookId)
  const members = useMembers(bookId, shared)
  // 공개 범위 필터는 정리할 나만 보기 거래가 남아 있을 때만 (D-34 이후 새로 생기지 않음)
  const privateSummary = usePrivateSummary(bookId, shared)
  const showVisibility = !!visibility || (privateSummary.data?.count ?? 0) > 0
  const [draft, setDraft] = useState(keyword)

  const onSearch = (event: FormEvent) => {
    event.preventDefault()
    onChange({ q: draft.trim() || undefined })
  }

  const selectClass = 'h-11 rounded-xl bg-surface px-3 text-sm ring-1 ring-line'
  const visibleCategories = categories.data?.filter((c) => type === 'ALL' || c.type === type) ?? []

  return (
    <div className="space-y-3">
      <div className="flex flex-wrap gap-3">
        <SegmentedControl
          label="거래 유형"
          options={TYPE_OPTIONS}
          value={type}
          onChange={(v) => onChange({ type: v === 'ALL' ? undefined : v, category: undefined })}
          className="w-full sm:w-64"
        />
        <form onSubmit={onSearch} role="search" className="flex min-w-0 flex-1 gap-2">
          <label className="sr-only" htmlFor="tx-search">거래명·메모 검색</label>
          <input
            id="tx-search"
            type="search"
            value={draft}
            onChange={(e) => setDraft(e.target.value)}
            placeholder="거래명·메모 검색"
            className="h-11 min-w-0 flex-1 rounded-xl bg-surface px-3 text-sm ring-1 ring-line"
          />
          <Button type="submit" variant="secondary">검색</Button>
        </form>
      </div>
      <div className="-mx-4 flex gap-2 overflow-x-auto px-4 pb-1 sm:mx-0 sm:flex-wrap sm:overflow-visible sm:px-0 [&>select]:shrink-0">
        <select
          aria-label="카테고리"
          value={categoryId ?? ''}
          onChange={(e) => onChange({ category: e.target.value || undefined })}
          className={selectClass}
        >
          <option value="">모든 카테고리</option>
          {visibleCategories.map((c) => (
            <option key={c.id} value={c.id}>{c.name}</option>
          ))}
        </select>
        {shared && (
          <>
            <select
              aria-label="결제자"
              value={memberId ?? ''}
              onChange={(e) => onChange({ member: e.target.value || undefined })}
              className={selectClass}
            >
              <option value="">모든 결제자</option>
              {members.data?.map((m) => (
                <option key={m.userId} value={m.userId}>{m.nickname}{m.me ? ' (나)' : ''}</option>
              ))}
            </select>
            {showVisibility && (
            <select
              aria-label="공개 범위"
              value={visibility ?? ''}
              onChange={(e) => onChange({ visibility: e.target.value || undefined })}
              className={selectClass}
            >
              <option value="">전체</option>
              <option value="BOOK">함께 보기 거래만</option>
              <option value="PRIVATE">정리할 나만 보기만</option>
            </select>
            )}
          </>
        )}
      </div>
    </div>
  )
}
