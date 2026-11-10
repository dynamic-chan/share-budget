import { useQuery } from '@tanstack/react-query'
import type { ReactNode } from 'react'
import { useSearchParams } from 'react-router'
import { toApiError } from '@/api/client'
import { transactionsApi } from '@/api/transactions'
import { PageHeader } from '@/components/layout/PageHeader'
import { Amount } from '@/components/ui/Amount'
import { ButtonLink } from '@/components/ui/Button'
import { Card } from '@/components/ui/Card'
import { Icon } from '@/components/ui/Icon'
import { MonthNavigator } from '@/components/ui/MonthNavigator'
import { EmptyState, ErrorState, LoadingState } from '@/components/ui/StateViews'
import { useScopedBook } from '@/features/books/hooks'
import { useCalendar } from '@/features/transactions/hooks'
import { TransactionRow } from '@/features/transactions/TransactionRow'
import { cn } from '@/lib/cn'
import { daysInMonth, firstWeekday, formatDay, isValidDate, isValidMonth, thisMonth, todayISO, WEEKDAYS } from '@/lib/date'
import { formatCompact } from '@/lib/format'
import { queryKeys } from '@/lib/queryKeys'

/** 월별 달력 (/books/:bookId/calendar?month=YYYY-MM&date=YYYY-MM-DD) */
export function CalendarPage() {
  const book = useScopedBook()
  const [params, setParams] = useSearchParams()
  const month = isValidMonth(params.get('month')) ? params.get('month')! : thisMonth()
  const today = todayISO()
  const selected = isValidDate(params.get('date')) && params.get('date')!.startsWith(month)
    ? params.get('date')!
    : today.startsWith(month) ? today : `${month}-01`

  const calendar = useCalendar(book.id, month)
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
      </div>

      {calendar.data && (
        <div className="mb-4 grid grid-cols-3 gap-2">
          <SummaryTile label="수입" value={<Amount value={calendar.data.income} type="INCOME" />} />
          <SummaryTile label="지출" value={<Amount value={calendar.data.expense} type="EXPENSE" />} />
          <SummaryTile label="수지" value={<Amount value={calendar.data.net} net />} />
        </div>
      )}

      <Card className="p-2 sm:p-4">
        {calendar.isError && <ErrorState message={toApiError(calendar.error).message} onRetry={() => void calendar.refetch()} />}
        <div role="grid" aria-label="월별 달력" className="grid grid-cols-7 gap-1">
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
                  'flex min-h-16 flex-col items-stretch rounded-lg p-1 text-left transition-colors sm:min-h-20 sm:p-1.5',
                  isSelected ? 'bg-accent-soft ring-2 ring-accent-strong' : 'hover:bg-canvas',
                )}
              >
                <span className={cn('text-xs font-semibold', date === today && 'grid size-5 place-items-center rounded-full bg-accent text-on-accent')}>
                  {Number(date.slice(8))}
                </span>
                {sum && sum.income > 0 && (
                  <span className="mt-auto truncate text-[10px] font-medium text-income tabular-nums sm:text-xs">+{formatCompact(sum.income)}</span>
                )}
                {sum && sum.expense > 0 && (
                  <span className={cn('truncate text-[10px] font-medium text-expense tabular-nums sm:text-xs', !(sum.income > 0) && 'mt-auto')}>
                    −{formatCompact(sum.expense)}
                  </span>
                )}
              </button>
            )
          })}
        </div>
      </Card>

      <DayTransactions bookId={book.id} date={selected} shared={book.type === 'SHARED'} />
    </>
  )
}

function SummaryTile({ label, value }: { label: string; value: ReactNode }) {
  return (
    <div className="rounded-xl bg-surface px-3 py-2.5 ring-1 ring-line/70">
      <p className="text-xs text-ink-muted">{label}</p>
      <p className="mt-0.5 truncate text-sm sm:text-base">{value}</p>
    </div>
  )
}

function DayTransactions({ bookId, date, shared }: { bookId: number; date: string; shared: boolean }) {
  const filter = { from: date, to: date }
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
