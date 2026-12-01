import { useQuery } from '@tanstack/react-query'
import type { ReactNode } from 'react'
import { useSearchParams } from 'react-router'
import { toApiError } from '@/api/client'
import { transactionsApi, type TransactionFilter } from '@/api/transactions'
import { PageHeader } from '@/components/layout/PageHeader'
import { Amount } from '@/components/ui/Amount'
import { ButtonLink } from '@/components/ui/Button'
import { Card } from '@/components/ui/Card'
import { Icon } from '@/components/ui/Icon'
import { MonthNavigator } from '@/components/ui/MonthNavigator'
import { Switch } from '@/components/ui/Switch'
import { EmptyState, ErrorState, LoadingState } from '@/components/ui/StateViews'
import { useScopedBook } from '@/features/books/hooks'
import { useCalendar } from '@/features/transactions/hooks'
import { PrivateSumNote } from '@/features/transactions/PrivateSumNote'
import { TransactionRow } from '@/features/transactions/TransactionRow'
import { cn } from '@/lib/cn'
import { daysInMonth, firstWeekday, formatDay, isValidDate, isValidMonth, thisMonth, todayISO, WEEKDAYS } from '@/lib/date'
import { fitFontVar } from '@/lib/fitText'
import { formatNumber } from '@/lib/format'
import { queryKeys } from '@/lib/queryKeys'
import { usePrefsStore } from '@/stores/prefsStore'

/**
 * 월별 달력 (/books/:bookId/calendar?month=YYYY-MM&date=YYYY-MM-DD).
 * 공유 가계부는 홈·통계와 같은 ‘내 나만 보기 포함’ 스위치를 따른다 (D-42): 끄면 합계·날짜별 목록 모두 함께 보기 거래만.
 */
export function CalendarPage() {
  const book = useScopedBook()
  const shared = book.type === 'SHARED'
  const includeMyPrivateSetting = usePrefsStore((s) => s.includeMyPrivate)
  const setIncludeMyPrivate = usePrefsStore((s) => s.setIncludeMyPrivate)
  const includeMyPrivate = !shared || includeMyPrivateSetting
  const [params, setParams] = useSearchParams()
  const month = isValidMonth(params.get('month')) ? params.get('month')! : thisMonth()
  const today = todayISO()
  const selected = isValidDate(params.get('date')) && params.get('date')!.startsWith(month)
    ? params.get('date')!
    : today.startsWith(month) ? today : `${month}-01`

  const calendar = useCalendar(book.id, month, includeMyPrivate)
  const sums = new Map(calendar.data?.days.map((d) => [d.date, d]) ?? [])

  const setMonth = (m: string) => setParams({ month: m }, { replace: true })
  const select = (date: string) => setParams({ month, date }, { replace: true })

  const blanks = firstWeekday(month)
  const days = Array.from({ length: daysInMonth(month) }, (_, i) => `${month}-${String(i + 1).padStart(2, '0')}`)

  return (
    <>
      <PageHeader title="달력" description={book.name} />

      <div className="mb-4 flex flex-wrap items-center justify-between gap-3">
        <MonthNavigator month={month} onChange={setMonth} />
        {shared && (
          <Switch
            checked={includeMyPrivate}
            onChange={setIncludeMyPrivate}
            label="내 나만 보기 포함"
            description="홈·통계도 함께 바뀌어요. 다른 구성원의 나만 보기는 들어가지 않아요"
            className="w-full rounded-xl bg-surface px-4 py-2.5 ring-1 ring-line sm:w-auto sm:gap-5"
          />
        )}
      </div>

      {calendar.data && (
        <div className="mb-4 grid grid-cols-3 gap-2">
          <SummaryTile label="수입" value={<Amount value={calendar.data.income} type="INCOME" fit />} />
          <SummaryTile label="지출" value={<Amount value={calendar.data.expense} type="EXPENSE" fit />} />
          <SummaryTile label="합계" value={<Amount value={calendar.data.net} net fit />} />
        </div>
      )}
      {calendar.data && (
        <PrivateSumNote
          income={calendar.data.privateIncome}
          expense={calendar.data.privateExpense}
          mode={includeMyPrivate ? 'included' : 'excluded'}
          className="-mt-2 mb-4 px-1"
        />
      )}

      {/* 휴대폰에서는 칸을 최대한 넓혀 금액 글자를 키운다 (Card 기본 여백 대신 직접 지정) */}
      <section className="rounded-card bg-surface px-1 py-2 shadow-card ring-1 ring-line sm:p-4">
        {calendar.isError && <ErrorState message={toApiError(calendar.error).message} onRetry={() => void calendar.refetch()} />}
        <div role="grid" aria-label="월별 달력" className="grid grid-cols-7 gap-0.5 sm:gap-1">
          {WEEKDAYS.map((w, i) => (
            <div
              key={w}
              role="columnheader"
              className={cn('py-1 text-center text-xs font-semibold', i === 0 ? 'text-expense' : i === 6 ? 'text-income' : 'text-ink-muted')}
            >
              {w}
            </div>
          ))}
          {Array.from({ length: blanks }, (_, i) => <div key={`blank-${i}`} aria-hidden="true" />)}
          {days.map((date) => {
            const sum = sums.get(date)
            const isSelected = date === selected
            return (
              <button
                key={date}
                type="button"
                role="gridcell"
                aria-selected={isSelected}
                aria-label={`${formatDay(date)}${sum ? `, 수입 ${sum.income}원, 지출 ${sum.expense}원` : ''}`}
                onClick={() => select(date)}
                className={cn(
                  // @container: 칸 너비를 기준으로 금액 글자 크기를 맞춘다 (DayAmount)
                  '@container flex min-h-16 min-w-0 flex-col items-stretch rounded-lg px-px py-1 text-left transition-colors sm:min-h-20 sm:p-1.5',
                  isSelected ? 'bg-accent-soft ring-2 ring-accent-strong' : 'hover:bg-canvas',
                )}
              >
                <span className={cn('ml-0.5 text-xs font-semibold sm:ml-0', date === today && 'grid size-5 place-items-center rounded-full bg-accent text-on-accent')}>
                  {Number(date.slice(8))}
                </span>
                {sum && sum.income > 0 && <DayAmount text={`+${formatNumber(sum.income)}`} className="mt-auto text-income" />}
                {sum && sum.expense > 0 && (
                  <DayAmount text={`−${formatNumber(sum.expense)}`} className={cn('text-expense', !(sum.income > 0) && 'mt-auto')} />
                )}
              </button>
            )
          })}
        </div>
      </section>

      <DayTransactions bookId={book.id} date={selected} shared={shared} onlyShared={!includeMyPrivate} />
    </>
  )
}

/**
 * 달력 칸의 금액 — 줄임 표기(1.3만) 없이 숫자 그대로 보여 주고, 칸보다 길면 잘리지 않게 글자 크기를 줄인다 (lib/fitText).
 * 상한: 휴대폰 11px, 그 이상 13px.
 */
function DayAmount({ text, className }: { text: string; className?: string }) {
  return (
    <span
      style={fitFontVar(text)}
      className={cn(
        'block overflow-hidden whitespace-nowrap font-num leading-tight font-semibold tracking-tight tabular-nums',
        'text-[length:min(0.6875rem,var(--fit))] sm:text-[length:min(0.8125rem,var(--fit))]',
        className,
      )}
    >
      {text}
    </span>
  )
}

function SummaryTile({ label, value }: { label: string; value: ReactNode }) {
  return (
    <div className="rounded-xl bg-surface px-3 py-2.5 ring-1 ring-line/70">
      <p className="text-xs text-ink-muted">{label}</p>
      <div className="@container mt-0.5 text-sm sm:text-base">{value}</div>
    </div>
  )
}

function DayTransactions({ bookId, date, shared, onlyShared }: { bookId: number; date: string; shared: boolean; onlyShared: boolean }) {
  // 스위치를 끄면 위 합계와 같은 범위가 되도록 함께 보기 거래만
  const filter: TransactionFilter = onlyShared ? { from: date, to: date, visibility: 'BOOK' } : { from: date, to: date }
  const list = useQuery({
    queryKey: queryKeys.tx.list(bookId, filter),
    queryFn: () => transactionsApi.list(bookId, filter, 0, 100),
  })

  return (
    <Card
      className="mt-4 p-3 sm:p-4"
      title={<span className="px-2">{formatDay(date)}</span>}
      action={
        <ButtonLink to={`/books/${bookId}/transactions/new?date=${date}`} variant="secondary" className="h-10">
          <Icon name="plus" size={16} />이 날 기록
        </ButtonLink>
      }
    >
      {list.isPending && <LoadingState lines={2} />}
      {list.isError && <ErrorState message={toApiError(list.error).message} onRetry={() => void list.refetch()} />}
      {list.data?.content.length === 0 && <EmptyState title="이 날 거래가 없어요" />}
      {list.data?.content.map((item) => (
        <TransactionRow key={item.id} bookId={bookId} item={item} shared={shared} />
      ))}
    </Card>
  )
}
