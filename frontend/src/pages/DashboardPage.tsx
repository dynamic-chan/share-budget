import type { ReactNode } from 'react'
import { useQuery } from '@tanstack/react-query'
import { Link, useSearchParams } from 'react-router'
import { toApiError } from '@/api/client'
import type { BookType } from '@/api/books'
import { statsApi, type Dashboard } from '@/api/stats'
import { PageHeader } from '@/components/layout/PageHeader'
import { Amount } from '@/components/ui/Amount'
import { Badge } from '@/components/ui/Badge'
import { BarList } from '@/components/ui/BarList'
import { ButtonLink } from '@/components/ui/Button'
import { Card } from '@/components/ui/Card'
import { MonthNavigator } from '@/components/ui/MonthNavigator'
import { EmptyState, ErrorState, LoadingState } from '@/components/ui/StateViews'
import { Switch } from '@/components/ui/Switch'
import { useCurrentBook } from '@/features/books/hooks'
import { InstallBanner } from '@/features/pwa/InstallBanner'
import { PrivateSumNote } from '@/features/transactions/PrivateSumNote'
import { cn } from '@/lib/cn'
import { isValidMonth, thisMonth, formatDay } from '@/lib/date'
import { useAuthStore } from '@/stores/authStore'
import { useBookStore } from '@/stores/bookStore'
import { usePrefsStore } from '@/stores/prefsStore'

/**
 * 통합 대시보드 (F12)
 * 개인 영역과 공유 가계부별 영역을 시각적으로 분리하고, 서로 다른 가계부 금액은 합산하지 않는다 (D-18).
 * 지금 열려 있는 가계부(로그인 직후엔 마지막으로 기록한 가계부, D-43)의 유형만 보여 준다 —
 * 개인 가계부면 개인 영역, 공유 가계부면 공유 영역(지금 가계부 카드 먼저). 최근 거래도 같은 유형만 (D-44).
 */
export function DashboardPage() {
  const nickname = useAuthStore((s) => s.user?.nickname)
  const [params, setParams] = useSearchParams()
  const month = isValidMonth(params.get('month')) ? params.get('month')! : thisMonth()
  const { book, books } = useCurrentBook()
  // 가계부 목록을 못 불러오면 두 영역을 모두 보여 준다
  const mode: BookType | undefined = book?.type
  const dashboard = useQuery({
    queryKey: ['dashboard', month, mode ?? 'ALL'],
    queryFn: () => statsApi.dashboard(month, mode),
    enabled: !books.isPending,
  })

  return (
    <>
      <PageHeader title={nickname ? `${nickname}님의 가계부` : '홈'} description="가계부마다 따로 집계해요. 서로 다른 가계부 금액은 합치지 않아요." />
      <InstallBanner />
      <div className="mb-4">
        <MonthNavigator month={month} onChange={(m) => setParams({ month: m }, { replace: true })} />
      </div>

      {(books.isPending || dashboard.isPending) && <Card><LoadingState lines={6} /></Card>}
      {dashboard.isError && <Card><ErrorState message={toApiError(dashboard.error).message} onRetry={() => void dashboard.refetch()} /></Card>}
      {dashboard.data && <DashboardBody data={dashboard.data} month={month} mode={mode} />}
    </>
  )
}

function DashboardBody({ data, month, mode }: { data: Dashboard; month: string; mode?: BookType }) {
  const setCurrentBookId = useBookStore((s) => s.setCurrentBookId)
  const currentBookId = useBookStore((s) => s.currentBookId)
  const showPersonal = mode !== 'SHARED'
  const showShared = mode !== 'PERSONAL'
  const single = showPersonal !== showShared
  const sharedBooks = [...data.sharedBooks].sort((x, y) => Number(y.bookId === currentBookId) - Number(x.bookId === currentBookId))
  const firstShared = sharedBooks[0]
  const includeMyPrivate = usePrefsStore((s) => s.includeMyPrivate)
  const setIncludeMyPrivate = usePrefsStore((s) => s.setIncludeMyPrivate)
  const p = data.personal

  return (
    <div className="grid grid-cols-1 gap-4 lg:grid-cols-2">
      {/* 개인 영역 */}
      {showPersonal && (
      <section aria-labelledby="personal-title" className={cn('rounded-card border-t-4 border-t-personal bg-surface p-5 shadow-card ring-1 ring-line', single && 'lg:col-span-2')}>
        <header className="mb-4 flex items-center justify-between">
          <h2 id="personal-title" className="font-semibold text-personal">개인</h2>
          {p && (
            <Link to={`/books/${p.bookId}/transactions?month=${month}`} onClick={() => setCurrentBookId(p.bookId)} className="text-sm text-ink-muted hover:text-ink">
              {p.name} 보기 ›
            </Link>
          )}
        </header>
        {p ? (
          <>
            <TotalsRow income={p.income} expense={p.expense} net={p.net} />
            <h3 className="mt-5 mb-3 text-sm font-semibold text-ink-muted">지출 많은 카테고리</h3>
            <BarList
              items={p.topCategories.map((c) => ({ key: c.categoryId ?? c.name, label: c.name, value: c.amount, note: `${c.ratio}%`, color: c.color ?? 'var(--color-personal)' }))}
              emptyText="이번 달 지출이 없어요"
            />
          </>
        ) : (
          <EmptyState title="개인 가계부가 없어요" />
        )}
        {single && firstShared && (
          <SwitchAreaLink onClick={() => setCurrentBookId(firstShared.bookId)}>공유 가계부 {data.sharedBooks.length}개 보기</SwitchAreaLink>
        )}
      </section>
      )}

      {/* 공유 영역 */}
      {showShared && (
      <section aria-labelledby="shared-title" className={cn('rounded-card border-t-4 border-t-shared bg-surface p-5 shadow-card ring-1 ring-line', single && 'lg:col-span-2')}>
        <header className="mb-4 flex items-center justify-between">
          <h2 id="shared-title" className="font-semibold text-shared">공유 가계부</h2>
          <Link to="/books?create=1" className="text-sm text-ink-muted hover:text-ink">+ 새 가계부</Link>
        </header>
        {data.sharedBooks.length === 0 ? (
          <EmptyState
            title="참여 중인 공유 가계부가 없어요"
            description="함께 쓰는 가계부를 만들고 구성원을 초대해 보세요."
            action={<ButtonLink to="/books?create=1" variant="secondary">공유 가계부 만들기</ButtonLink>}
          />
        ) : (
          <>
          <Switch
            checked={includeMyPrivate}
            onChange={setIncludeMyPrivate}
            label="내 나만 보기 포함"
            description="합계에 내 나만 보기 거래도 더해요. 다른 구성원의 나만 보기는 들어가지 않아요"
            className="mb-3 rounded-xl bg-canvas px-4 py-2.5"
          />
          <ul className={cn('grid grid-cols-1 gap-3', single && sharedBooks.length > 1 && 'lg:grid-cols-2')}>
            {sharedBooks.map((b) => {
              // 스위치를 켜면 본인에게만 내려온 내 나만 보기 금액을 더한다 (D-42). 내 결제·부담은 정산 기준이라 그대로
              const income = b.income + (includeMyPrivate ? b.myPrivateIncome : 0)
              const expense = b.expense + (includeMyPrivate ? b.myPrivateExpense : 0)
              return (
              <li key={b.bookId}>
                <Link
                  to={`/books/${b.bookId}/transactions?month=${month}`}
                  onClick={() => setCurrentBookId(b.bookId)}
                  className="lift block rounded-xl bg-surface p-4 ring-1 ring-line"
                >
                  <div className="mb-3 flex items-center gap-2">
                    <span className="size-2.5 rounded-full" style={{ backgroundColor: b.color ?? 'var(--color-shared)' }} />
                    <span className="truncate font-semibold">{b.name}</span>
                    <span className="text-xs text-ink-subtle">{b.memberCount}명</span>
                  </div>
                  <TotalsRow income={income} expense={expense} net={income - expense} compact />
                  <p className="mt-3 flex flex-wrap gap-x-4 gap-y-1 border-t border-line pt-3 text-xs text-ink-muted">
                    <span>내가 결제 <strong className="font-semibold text-ink tabular-nums">{b.myPaid.toLocaleString('ko-KR')}원</strong></span>
                    <span>내 부담 <strong className="font-semibold text-ink tabular-nums">{b.myBurden.toLocaleString('ko-KR')}원</strong></span>
                  </p>
                  <PrivateSumNote income={b.myPrivateIncome} expense={b.myPrivateExpense} mode={includeMyPrivate ? 'included' : 'excluded'} className="mt-2" />
                </Link>
              </li>
              )
            })}
          </ul>
          </>
        )}
        {single && p && <SwitchAreaLink onClick={() => setCurrentBookId(p.bookId)}>개인 가계부 보기</SwitchAreaLink>}
      </section>
      )}

      {/* 최근 거래 */}
      <Card title="최근 거래" className="lg:col-span-2">
        {data.recentTransactions.length === 0 ? (
          <EmptyState title="아직 기록한 거래가 없어요" />
        ) : (
          <ul className="divide-y divide-line">
            {data.recentTransactions.map((t) => (
              <li key={t.id}>
                <Link
                  to={`/books/${t.bookId}/transactions/${t.id}`}
                  onClick={() => setCurrentBookId(t.bookId)}
                  className="flex min-h-14 items-center gap-3 py-2.5"
                >
                  <span className="min-w-0 flex-1">
                    <span className="flex items-center gap-1.5">
                      <span className="truncate font-medium">{t.title}</span>
                      {t.visibility === 'PRIVATE' && <Badge tone="personal">나만</Badge>}
                    </span>
                    <span className="block truncate text-xs text-ink-muted">
                      {t.bookName} · {formatDay(t.transactionDate)}{t.categoryName ? ` · ${t.categoryName}` : ''}
                    </span>
                  </span>
                  <Amount value={t.amount} type={t.type} className="shrink-0" />
                </Link>
              </li>
            ))}
          </ul>
        )}
      </Card>
    </div>
  )
}

/** 홈에서 다른 유형의 가계부로 바꾸기 (지금 가계부를 바꾸므로 상단 가계부 전환과 같다) */
function SwitchAreaLink({ onClick, children }: { onClick: () => void; children: ReactNode }) {
  return (
    <div className="mt-4 border-t border-line pt-3 text-right">
      <button type="button" onClick={onClick} className="text-sm text-ink-muted hover:text-ink">
        {children} ›
      </button>
    </div>
  )
}

function TotalsRow({ income, expense, net, compact }: { income: number; expense: number; net: number; compact?: boolean }) {
  // 좁은 화면에서는 세 칸이 금액보다 좁아질 수 있다 → 칸 너비(@container)에 맞춰 글자를 줄인다(fit).
  const size = cn('@container min-w-0', compact ? 'text-[15px] sm:text-base' : 'text-[15px] sm:text-xl')
  return (
    <dl className="grid grid-cols-3 gap-2">
      <div className="min-w-0"><dt className="text-xs text-ink-muted">수입</dt><dd className={size}><Amount value={income} type="INCOME" fit /></dd></div>
      <div className="min-w-0"><dt className="text-xs text-ink-muted">지출</dt><dd className={size}><Amount value={expense} type="EXPENSE" fit /></dd></div>
      <div className="min-w-0"><dt className="text-xs text-ink-muted">합계</dt><dd className={size}><Amount value={net} net fit /></dd></div>
    </dl>
  )
}
