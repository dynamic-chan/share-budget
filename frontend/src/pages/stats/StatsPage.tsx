import { useQuery } from '@tanstack/react-query'
import { useState } from 'react'
import { useSearchParams } from 'react-router'
import { toApiError } from '@/api/client'
import { statsApi, type MonthlyStats } from '@/api/stats'
import type { TransactionType } from '@/api/transactions'
import { PageHeader } from '@/components/layout/PageHeader'
import { Amount } from '@/components/ui/Amount'
import { BarList } from '@/components/ui/BarList'
import { Card } from '@/components/ui/Card'
import { MonthNavigator } from '@/components/ui/MonthNavigator'
import { SegmentedControl } from '@/components/ui/SegmentedControl'
import { ErrorState, LoadingState } from '@/components/ui/StateViews'
import { Switch } from '@/components/ui/Switch'
import { useScopedBook } from '@/features/books/hooks'
import { isValidMonth, thisMonth } from '@/lib/date'
import { categoryColor } from '@/lib/categoryColor'
import { formatAmount, formatCompact } from '@/lib/format'
import { usePrefsStore } from '@/stores/prefsStore'

/**
 * 통계 (/books/:bookId/stats) — 공유 가계부는 공유 거래만 집계 (D-03).
 * ‘내 나만 보기 포함’을 켜면 월 요약·카테고리·연간에 내 나만 보기 거래를 더한다 (D-42). 구성원별은 항상 공유 거래만.
 */
export function StatsPage() {
  const book = useScopedBook()
  const shared = book.type === 'SHARED'
  const [params, setParams] = useSearchParams()
  const month = isValidMonth(params.get('month')) ? params.get('month')! : thisMonth()
  const setMonth = (m: string) => setParams({ month: m }, { replace: true })
  const includeMyPrivateSetting = usePrefsStore((s) => s.includeMyPrivate)
  const setIncludeMyPrivate = usePrefsStore((s) => s.setIncludeMyPrivate)
  const includeMyPrivate = shared && includeMyPrivateSetting

  return (
    <>
      <PageHeader
        title="통계"
        description={shared ? `${book.name} · 함께 보는 거래 기준${includeMyPrivate ? ' + 내 나만 보기 거래' : ' (나만 보기 거래 제외)'}` : book.name}
      />
      <div className="mb-4 flex flex-wrap items-center justify-between gap-3">
        <MonthNavigator month={month} onChange={setMonth} />
        {shared && (
          <Switch
            checked={includeMyPrivate}
            onChange={setIncludeMyPrivate}
            label="내 나만 보기 포함"
            description="다른 구성원의 나만 보기는 들어가지 않아요"
            className="w-full rounded-xl bg-surface px-4 py-2.5 ring-1 ring-line sm:w-auto sm:gap-5"
          />
        )}
      </div>
      <div className="grid gap-4 lg:grid-cols-2">
        <MonthlyCard bookId={book.id} month={month} includeMyPrivate={includeMyPrivate} />
        <CategoryCard bookId={book.id} month={month} includeMyPrivate={includeMyPrivate} shared={shared} />
        {shared && <MemberCard bookId={book.id} month={month} />}
        <YearlyCard bookId={book.id} year={Number(month.slice(0, 4))} includeMyPrivate={includeMyPrivate} />
      </div>
    </>
  )
}

function MonthlyCard({ bookId, month, includeMyPrivate }: { bookId: number; month: string; includeMyPrivate: boolean }) {
  const q = useQuery({
    queryKey: ['stats', bookId, 'monthly', month, includeMyPrivate],
    queryFn: () => statsApi.monthly(bookId, month, includeMyPrivate),
  })
  return (
    <Card title="이번 달 요약">
      {q.isPending && <LoadingState lines={3} />}
      {q.isError && <ErrorState message={toApiError(q.error).message} onRetry={() => void q.refetch()} />}
      {q.data && (
        <dl className="divide-y divide-line">
          <CompareRow label="수입" type="INCOME" data={q.data} />
          <CompareRow label="지출" type="EXPENSE" data={q.data} />
          <div className="flex items-center justify-between py-3">
            <dt className="text-sm text-ink-muted">합계</dt>
            <dd><Amount value={q.data.current.net} net className="text-lg" /></dd>
          </div>
        </dl>
      )}
    </Card>
  )
}

function CompareRow({ label, type, data }: { label: string; type: TransactionType; data: MonthlyStats }) {
  const income = type === 'INCOME'
  const current = income ? data.current.income : data.current.expense
  const diff = income ? data.incomeDiff : data.expenseDiff
  const rate = income ? data.incomeRate : data.expenseRate
  const arrow = diff > 0 ? '▲' : diff < 0 ? '▼' : ''
  return (
    <div className="flex items-center justify-between gap-3 py-3">
      <dt className="text-sm text-ink-muted">{label}</dt>
      <dd className="text-right">
        <Amount value={current} type={type} className="text-lg" />
        <p className="text-xs text-ink-subtle tabular-nums">
          전월 대비 {arrow} {formatAmount(Math.abs(diff))}{rate != null ? ` (${rate > 0 ? '+' : ''}${rate}%)` : ''}
        </p>
      </dd>
    </div>
  )
}

function CategoryCard({ bookId, month, includeMyPrivate, shared }: { bookId: number; month: string; includeMyPrivate: boolean; shared: boolean }) {
  const [type, setType] = useState<TransactionType>('EXPENSE')
  const q = useQuery({
    queryKey: ['stats', bookId, 'categories', month, type, includeMyPrivate],
    queryFn: () => statsApi.categories(bookId, month, type, includeMyPrivate),
  })
  // 그 달·그 카테고리 거래 목록. 상위 카테고리로 거르면 세부 항목 거래도 나온다 (D-40).
  // 공유 가계부에서 스위치가 꺼져 있으면 통계와 같은 범위(함께 보기)만
  const listLink = (categoryId: number) => {
    const p = new URLSearchParams({ month, type, category: String(categoryId) })
    if (shared && !includeMyPrivate) p.set('visibility', 'BOOK')
    return `/books/${bookId}/transactions?${p}`
  }
  return (
    <Card
      title="카테고리별"
      action={
        <SegmentedControl
          label="유형"
          options={[{ value: 'EXPENSE', label: '지출' }, { value: 'INCOME', label: '수입' }] as const}
          value={type}
          onChange={setType}
          className="w-36"
        />
      }
    >
      {q.isPending && <LoadingState lines={4} />}
      {q.isError && <ErrorState message={toApiError(q.error).message} onRetry={() => void q.refetch()} />}
      {q.data && (
        <BarList
          items={q.data.categories.map((c) => {
            const color = c.categoryId ? categoryColor(c.name, c.color) : 'var(--color-ink-subtle)'
            return {
              key: c.categoryId ?? c.name,
              label: `${c.name} · ${c.count}건`,
              value: c.amount,
              note: `${c.ratio}%`,
              color,
              // 미분류는 목록에서 따로 거를 수 없어 링크 없음
              to: c.categoryId != null ? listLink(c.categoryId) : undefined,
              children: c.children?.map((s) => ({
                key: `${s.categoryId}-${s.name}`,
                label: `${s.name} · ${s.count}건`,
                value: s.amount,
                note: `${s.ratio}%`,
                color,
                // '세부 미지정'(상위에 바로 기록)은 상위로 거르면 세부 항목까지 섞여 링크 없음
                to: s.categoryId != null && s.categoryId !== c.categoryId ? listLink(s.categoryId) : undefined,
              })),
            }
          })}
          emptyText={type === 'EXPENSE' ? '이번 달 지출이 없어요' : '이번 달 수입이 없어요'}
        />
      )}
    </Card>
  )
}

function MemberCard({ bookId, month }: { bookId: number; month: string }) {
  const q = useQuery({ queryKey: ['stats', bookId, 'members', month], queryFn: () => statsApi.members(bookId, month) })
  return (
    <Card title="구성원별 지출">
      {q.isPending && <LoadingState lines={3} />}
      {q.isError && <ErrorState message={toApiError(q.error).message} onRetry={() => void q.refetch()} />}
      {q.data && q.data.members.length === 0 && <p className="py-6 text-center text-sm text-ink-subtle">이번 달 공유 지출이 없어요</p>}
      {q.data && q.data.members.length > 0 && (
        <table className="w-full text-sm">
          <caption className="sr-only">구성원별 결제액·부담액·차액</caption>
          <thead>
            <tr className="text-left text-xs text-ink-muted">
              <th scope="col" className="py-2 font-medium">구성원</th>
              <th scope="col" className="py-2 text-right font-medium">결제</th>
              <th scope="col" className="py-2 text-right font-medium">부담</th>
              <th scope="col" className="py-2 text-right font-medium">차액</th>
            </tr>
          </thead>
          <tbody className="divide-y divide-line tabular-nums">
            {q.data.members.map((m) => (
              <tr key={m.userId}>
                <th scope="row" className="py-2.5 text-left font-medium">{m.nickname}</th>
                <td className="py-2.5 text-right">{formatAmount(m.paid)}</td>
                <td className="py-2.5 text-right">{formatAmount(m.burden)}</td>
                <td className="py-2.5 text-right"><Amount value={m.balance} net /></td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
      <p className="mt-3 text-xs text-ink-subtle">차액 = 결제 − 부담. 양수는 받을 돈, 음수는 보낼 돈이에요(정산 전 참고값).</p>
    </Card>
  )
}

function YearlyCard({ bookId, year, includeMyPrivate }: { bookId: number; year: number; includeMyPrivate: boolean }) {
  const q = useQuery({
    queryKey: ['stats', bookId, 'yearly', year, includeMyPrivate],
    queryFn: () => statsApi.yearly(bookId, year, includeMyPrivate),
  })
  const max = q.data ? Math.max(...q.data.months.flatMap((m) => [m.income, m.expense]), 1) : 1
  return (
    <Card title={`${year}년 월별 추이`}>
      {q.isPending && <LoadingState lines={4} />}
      {q.isError && <ErrorState message={toApiError(q.error).message} onRetry={() => void q.refetch()} />}
      {q.data && (
        <>
          <div className="flex h-40 items-end gap-1" role="img" aria-label={`${year}년 수입 ${q.data.total.income}원, 지출 ${q.data.total.expense}원`}>
            {q.data.months.map((m) => (
              <div key={m.month} className="flex h-full flex-1 flex-col items-center justify-end gap-0.5" title={`${m.month}월 수입 ${formatAmount(m.income)} · 지출 ${formatAmount(m.expense)}`}>
                <div className="flex w-full flex-1 items-end justify-center gap-px">
                  <div className="w-1/2 max-w-2 rounded-t bg-income" style={{ height: `${(m.income / max) * 100}%` }} />
                  <div className="w-1/2 max-w-2 rounded-t bg-expense" style={{ height: `${(m.expense / max) * 100}%` }} />
                </div>
                <span className="text-[10px] text-ink-subtle">{m.month}</span>
              </div>
            ))}
          </div>
          <p className="mt-3 flex gap-4 text-xs text-ink-muted">
            <span><span className="mr-1 inline-block size-2 rounded-sm bg-income" />수입 {formatCompact(q.data.total.income)}</span>
            <span><span className="mr-1 inline-block size-2 rounded-sm bg-expense" />지출 {formatCompact(q.data.total.expense)}</span>
          </p>
        </>
      )}
    </Card>
  )
}
