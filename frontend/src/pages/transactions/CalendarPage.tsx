import { useQuery } from '@tanstack/react-query'
import type { ReactNode } from 'react'
import { useSearchParams } from 'react-router'
import type { Book } from '@/api/books'
import { toApiError } from '@/api/client'
import { transactionsApi, type DailySum } from '@/api/transactions'
import { PageHeader } from '@/components/layout/PageHeader'
import { Amount } from '@/components/ui/Amount'
import { ButtonLink } from '@/components/ui/Button'
import { Card } from '@/components/ui/Card'
import { Icon } from '@/components/ui/Icon'
import { MonthNavigator } from '@/components/ui/MonthNavigator'
import { EmptyState, ErrorState, LoadingState } from '@/components/ui/StateViews'
import { usePersonalBook, useScopedBook } from '@/features/books/hooks'
import { useCalendar } from '@/features/transactions/hooks'
import { PrivateCleanupBanner } from '@/features/transactions/PrivateCleanup'
import { PrivateSumNote } from '@/features/transactions/PrivateSumNote'
import { TransactionRow } from '@/features/transactions/TransactionRow'
import { cn } from '@/lib/cn'
import { daysInMonth, firstWeekday, formatDay, isValidDate, isValidMonth, thisMonth, todayISO, WEEKDAYS } from '@/lib/date'
import { fitFontVar } from '@/lib/fitText'
import { formatNumber, formatSignedAmount } from '@/lib/format'
import { queryKeys } from '@/lib/queryKeys'
import { useViewPrefsStore } from '@/stores/viewPrefsStore'

/**
 * 월별 달력 (/books/:bookId/calendar?month=YYYY-MM&date=YYYY-MM-DD)
 * 공유 가계부에서는 "내 개인 거래 함께 보기"로 개인 가계부 금액을 개인 색으로 따로 보여 준다 (D-34). 두 가계부 금액은 합치지 않는다 (D-18).
 */
export function CalendarPage() {
  const book = useScopedBook()
  const shared = book.type === 'SHARED'
  const [params, setParams] = useSearchParams()
  const month = isValidMonth(params.get('month')) ? params.get('month')! : thisMonth()
  const today = todayISO()
  const selected = isValidDate(params.get('date')) && params.get('date')!.startsWith(month)
    ? params.get('date')!
    : today.startsWith(month) ? today : `${month}-01`

  const personalBook = usePersonalBook()
  const showPersonalPref = useViewPrefsStore((s) => s.calendarShowPersonal)
  const setShowPersonal = useViewPrefsStore((s) => s.setCalendarShowPersonal)
  const canOverlay = shared && personalBook != null
  const showPersonal = canOverlay && showPersonalPref

  const calendar = useCalendar(book.id, month)
  const personalCalendar = useCalendar(personalBook?.id ?? 0, month, showPersonal)
  const sums = new Map(calendar.data?.days.map((d) => [d.date, d]) ?? [])
  const personalSums = new Map(showPersonal ? personalCalendar.data?.days.map((d) => [d.date, d]) ?? [] : [])

  const setMonth = (m: string) => setParams({ month: m }, { replace: true })
  const select = (date: string) => setParams({ month, date }, { replace: true })

  const blanks = firstWeekday(month)
  const days = Array.from({ length: daysInMonth(month) }, (_, i) => `${month}-${String(i + 1).padStart(2, '0')}`)

  return (
    <>
      <PageHeader title="달력" description={book.name} />

      <PrivateCleanupBanner bookId={book.id} shared={shared} />

      <div className="mb-4 flex flex-wrap items-center justify-between gap-3">
        <MonthNavigator month={month} onChange={setMonth} />
        {canOverlay && (
          <button
            type="button"
            role="switch"
            aria-checked={showPersonal}
            onClick={() => setShowPersonal(!showPersonal)}
            className="inline-flex h-11 items-center gap-2 rounded-xl px-2 text-sm font-medium text-ink-muted hover:bg-canvas hover:text-ink"
          >
            <span
              aria-hidden="true"
              className={cn('relative h-6 w-10 rounded-full ring-1 transition-colors', showPersonal ? 'bg-personal ring-personal' : 'bg-canvas ring-line')}
            >
              <span className={cn('absolute top-0.5 size-5 rounded-full bg-surface shadow transition-[left]', showPersonal ? 'left-[1.125rem]' : 'left-0.5')} />
            </span>
            내 개인 거래 함께 보기
          </button>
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
        <PrivateSumNote income={calendar.data.privateIncome} expense={calendar.data.privateExpense} mode="included" className="-mt-2 mb-4 px-1" />
      )}
      {showPersonal && personalCalendar.data && personalBook && (
        <PersonalMonthLine book={personalBook} income={personalCalendar.data.income} expense={personalCalendar.data.expense} />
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
            const mine = personalSums.get(date)
            const isSelected = date === selected
            return (
              <button
                key={date}
                type="button"
                role="gridcell"
                aria-selected={isSelected}
                aria-label={dayLabel(date, sum, mine)}
                onClick={() => select(date)}
                className={cn(
                  // @container: 칸 너비를 기준으로 금액 글자 크기를 맞춘다 (DayAmount)
                  '@container flex min-h-16 min-w-0 flex-col items-stretch rounded-lg px-px py-1 text-left transition-colors sm:min-h-20 sm:p-1.5',
                  isSelected ? 'bg-accent-soft ring-2 ring-accent-strong' : 'hover:bg-canvas',
                )}
              >
                <span className={cn('ml-0.5 mb-auto text-xs font-semibold sm:ml-0', date === today && 'grid size-5 place-items-center rounded-full bg-accent text-on-accent')}>
                  {Number(date.slice(8))}
                </span>
                {sum && sum.income > 0 && <DayAmount text={`+${formatNumber(sum.income)}`} className="text-income" />}
                {sum && sum.expense > 0 && <DayAmount text={`−${formatNumber(sum.expense)}`} className="text-expense" />}
                {mine && mine.income > 0 && <DayAmount text={`+${formatNumber(mine.income)}`} className="text-personal" />}
                {mine && mine.expense > 0 && <DayAmount text={`−${formatNumber(mine.expense)}`} className="text-personal" />}
              </button>
            )
          })}
        </div>
        {showPersonal && (
          <p className="mt-2 flex flex-wrap gap-x-4 gap-y-1 px-1 text-xs text-ink-muted">
            <span className="inline-flex items-center gap-1.5"><span aria-hidden="true" className="size-2 rounded-full bg-income" />이 가계부</span>
            <span className="inline-flex items-center gap-1.5"><span aria-hidden="true" className="size-2 rounded-full bg-personal" />{personalBook?.name ?? '개인 가계부'} (합치지 않고 따로 표시)</span>
          </p>
        )}
      </section>

      <DayTransactions book={book} date={selected} />
      {showPersonal && personalBook && <DayTransactions book={personalBook} date={selected} personal />}
    </>
  )
}

function dayLabel(date: string, sum?: DailySum, mine?: DailySum) {
  let label = formatDay(date)
  if (sum) label += `, 수입 ${sum.income}원, 지출 ${sum.expense}원`
  if (mine && (mine.income > 0 || mine.expense > 0)) label += `, 개인 가계부 수입 ${mine.income}원, 지출 ${mine.expense}원`
  return label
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

/** 겹쳐 보기 중인 개인 가계부의 이달 합계 — 위 공유 합계와 섞이지 않게 따로 한 줄로 */
function PersonalMonthLine({ book, income, expense }: { book: Book; income: number; expense: number }) {
  return (
    <p className="-mt-2 mb-4 flex flex-wrap items-center gap-x-2 gap-y-1 px-1 text-xs text-ink-muted">
      <span className="inline-flex items-center gap-1.5 font-semibold text-personal">
        <span aria-hidden="true" className="size-2 rounded-full bg-personal" />
        {book.name}
      </span>
      <span className="font-num font-semibold tabular-nums text-ink">
        수입 {formatSignedAmount(income, 'INCOME')} · 지출 {formatSignedAmount(expense, 'EXPENSE')}
      </span>
      <span>(위 합계에 들어가지 않아요)</span>
    </p>
  )
}

function DayTransactions({ book, date, personal }: { book: Book; date: string; personal?: boolean }) {
  const filter = { from: date, to: date }
  const list = useQuery({
    queryKey: queryKeys.tx.list(book.id, filter),
    queryFn: () => transactionsApi.list(book.id, filter, 0, 100),
  })

  return (
    <Card
      className={cn('mt-4 p-3 sm:p-4', personal && 'border-l-4 border-l-personal')}
      title={
        <span className="px-2">
          {formatDay(date)}
          {personal && <span className="ml-2 text-sm font-semibold text-personal">{book.name}</span>}
        </span>
      }
      action={
        <ButtonLink to={`/books/${book.id}/transactions/new?date=${date}`} variant="secondary" className="h-10">
          <Icon name="plus" size={16} />{personal ? '개인 기록' : '이 날 기록'}
        </ButtonLink>
      }
    >
      {list.isPending && <LoadingState lines={2} />}
      {list.isError && <ErrorState message={toApiError(list.error).message} onRetry={() => void list.refetch()} />}
      {list.data?.content.length === 0 && <EmptyState title={personal ? '이 날 개인 거래가 없어요' : '이 날 거래가 없어요'} />}
      {list.data?.content.map((item) => (
        <TransactionRow key={item.id} bookId={book.id} item={item} shared={book.type === 'SHARED'} />
      ))}
    </Card>
  )
}
