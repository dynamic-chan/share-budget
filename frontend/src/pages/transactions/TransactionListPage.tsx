import { useInfiniteQuery, useQuery } from '@tanstack/react-query'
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
import { useCalendar, useCategories, useMembers } from '@/features/transactions/hooks'
import { TransactionRow } from '@/features/transactions/TransactionRow'
import { formatDay, isValidMonth, monthRange, thisMonth } from '@/lib/date'
import { queryKeys } from '@/lib/queryKeys'
import { categoryOptions } from '@/lib/categoryTree'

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
  const filtered = type !== 'ALL' || !!keyword || !!categoryId || !!memberId || !!visibility
  // 필터를 걸면 위 합계를 조건에 맞는 거래 기준으로 (통계에서 카테고리를 눌러 들어온 경우 등)
  const totals = useQuery({
    queryKey: queryKeys.tx.totals(book.id, filter),
    queryFn: () => transactionsApi.totals(book.id, filter),
    enabled: filtered,
  })
  const items = list.data?.pages.flatMap((p) => p.content) ?? []
  const groups = groupByDate(items)
  const dayTotals = new Map(calendar.data?.days.map((d) => [d.date, d]) ?? [])

  return (
    <>
      <PageHeader
        title="거래 내역"
        action={
          <div className="flex gap-2">
            <ButtonLink to={`/books/${book.id}/import`} variant="secondary">
              <Icon name="upload" size={18} />가져오기
            </ButtonLink>
            <ButtonLink to={`/books/${book.id}/transactions/new`} className="hidden lg:inline-flex">
              <Icon name="plus" size={18} />거래 등록
            </ButtonLink>
          </div>
        }
      />

      <div className="mb-4 flex flex-wrap items-center justify-between gap-3">
        <MonthNavigator month={month} onChange={(m) => update({ month: m })} />
        {!filtered && calendar.data && (
          <div className="flex gap-4 text-sm">
            <span>수입 <Amount value={calendar.data.income} type="INCOME" /></span>
            <span>지출 <Amount value={calendar.data.expense} type="EXPENSE" /></span>
          </div>
        )}
        {filtered && totals.data && (
          <div className="flex flex-wrap items-baseline gap-x-4 gap-y-1 text-sm" aria-live="polite">
            <span className="text-ink-muted">조건에 맞는 거래 {totals.data.count}건</span>
            {(type !== 'EXPENSE' || totals.data.income > 0) && <span>수입 <Amount value={totals.data.income} type="INCOME" /></span>}
            {(type !== 'INCOME' || totals.data.expense > 0) && <span>지출 <Amount value={totals.data.expense} type="EXPENSE" /></span>}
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
  const [draft, setDraft] = useState(keyword)

  const onSearch = (event: FormEvent) => {
    event.preventDefault()
    onChange({ q: draft.trim() || undefined })
  }

  const selectClass = 'h-11 rounded-xl bg-surface px-3 text-base ring-1 ring-line sm:text-sm'
  // 숨긴 기본 카테고리는 빼되 지금 거른 값은 남긴다. 상위를 고르면 세부 항목 거래도 함께 나온다
  const visibleCategories = categoryOptions(categories.data ?? [], type === 'ALL' ? undefined : type, categoryId)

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
            className="h-11 min-w-0 flex-1 rounded-xl bg-surface px-3 text-base ring-1 ring-line sm:text-sm"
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
            <option key={c.id} value={c.id}>{c.label}</option>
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
            <select
              aria-label="공개 범위"
              value={visibility ?? ''}
              onChange={(e) => onChange({ visibility: e.target.value || undefined })}
              className={selectClass}
            >
              <option value="">공유 + 나만 보기</option>
              <option value="BOOK">공유 거래만</option>
              <option value="PRIVATE">나만 보는 거래만</option>
            </select>
          </>
        )}
      </div>
    </div>
  )
}
