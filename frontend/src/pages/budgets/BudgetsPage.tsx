import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState, type FormEvent } from 'react'
import { useSearchParams } from 'react-router'
import { toApiError } from '@/api/client'
import { budgetsApi, type BudgetData, type BudgetItem } from '@/api/settlements'
import type { Book } from '@/api/books'
import { PageHeader } from '@/components/layout/PageHeader'
import { Button } from '@/components/ui/Button'
import { Card } from '@/components/ui/Card'
import { FormAlert } from '@/components/ui/FormAlert'
import { MonthNavigator } from '@/components/ui/MonthNavigator'
import { EmptyState, ErrorState, LoadingState } from '@/components/ui/StateViews'
import { useScopedBook } from '@/features/books/hooks'
import { useCategories } from '@/features/transactions/hooks'
import { cn } from '@/lib/cn'
import { addMonths, formatMonth, isValidMonth, thisMonth } from '@/lib/date'
import { formatAmount } from '@/lib/format'
import { parseWon } from '@/lib/shares'
import { categoryTree } from '@/lib/categoryTree'

/** 예산 관리 (/books/:bookId/budgets) — 공유 가계부는 공유 지출 기준 (D-03), 설정은 관리자 */
export function BudgetsPage() {
  const book = useScopedBook()
  const [params, setParams] = useSearchParams()
  const month = isValidMonth(params.get('month')) ? params.get('month')! : thisMonth()
  const [editing, setEditing] = useState(false)
  const budget = useQuery({ queryKey: ['budgets', book.id, month], queryFn: () => budgetsApi.get(book.id, month) })
  const isAdmin = book.myRole === 'ADMIN'

  return (
    <>
      <PageHeader
        title="예산"
        description={book.type === 'SHARED' ? `${book.name} · 함께 보는 지출 기준` : book.name}
        action={isAdmin && budget.data && !editing && <Button variant="secondary" onClick={() => setEditing(true)}>예산 설정</Button>}
      />
      <div className="mb-4">
        <MonthNavigator month={month} onChange={(m) => { setEditing(false); setParams({ month: m }, { replace: true }) }} />
      </div>

      {budget.isPending && <Card><LoadingState lines={4} /></Card>}
      {budget.isError && <Card><ErrorState message={toApiError(budget.error).message} onRetry={() => void budget.refetch()} /></Card>}
      {budget.data && (editing ? (
        <BudgetEditor key={month} book={book} month={month} data={budget.data} onDone={() => setEditing(false)} />
      ) : (
        <BudgetView book={book} month={month} data={budget.data} onEdit={() => setEditing(true)} />
      ))}
    </>
  )
}

function BudgetView({ book, month, data, onEdit }: { book: Book; month: string; data: BudgetData; onEdit: () => void }) {
  const queryClient = useQueryClient()
  const isAdmin = book.myRole === 'ADMIN'
  const prev = addMonths(month, -1)
  const copy = useMutation({
    mutationFn: () => budgetsApi.copy(book.id, prev, month),
    onSuccess: (d) => queryClient.setQueryData(['budgets', book.id, month], d),
  })
  const empty = !data.total && data.categories.length === 0

  if (empty) {
    return (
      <Card>
        <EmptyState
          title={`${formatMonth(month)} 예산이 없어요`}
          description={`이번 달 지출 ${formatAmount(data.totalSpent)}`}
          action={isAdmin && (
            <div className="flex flex-wrap justify-center gap-2">
              <Button onClick={onEdit}>예산 설정</Button>
              <Button variant="secondary" onClick={() => copy.mutate()} disabled={copy.isPending}>{formatMonth(prev)} 예산 복사</Button>
            </div>
          )}
        />
        {copy.error && <FormAlert>{toApiError(copy.error).message}</FormAlert>}
      </Card>
    )
  }

  return (
    <div className="grid gap-4 lg:grid-cols-2">
      <Card title="월 전체 예산">
        {data.total ? <BudgetBar item={data.total} large /> : <p className="text-sm text-ink-muted">월 전체 예산 없음 · 이번 달 지출 {formatAmount(data.totalSpent)}</p>}
      </Card>
      <Card title="카테고리 예산">
        {data.categories.length === 0 ? (
          <p className="text-sm text-ink-muted">카테고리 예산이 없어요.</p>
        ) : (
          <ul className="space-y-4">
            {data.categories.map((c) => <li key={c.budgetId}><BudgetBar item={c} /></li>)}
          </ul>
        )}
      </Card>
    </div>
  )
}

function BudgetBar({ item, large }: { item: BudgetItem; large?: boolean }) {
  const rate = item.usageRate ?? (item.spent > 0 ? 100 : 0)
  const warn = !item.exceeded && rate >= 80
  return (
    <div>
      <div className="mb-1.5 flex items-baseline justify-between gap-3">
        <span className={cn('font-semibold', large && 'text-lg')}>{item.categoryName ?? '전체'}</span>
        <span className="text-sm tabular-nums text-ink-muted">
          {formatAmount(item.spent)} / {formatAmount(item.amount)}
        </span>
      </div>
      <div
        role="progressbar"
        aria-valuemin={0}
        aria-valuemax={100}
        aria-valuenow={Math.min(rate, 100)}
        aria-label={`${item.categoryName ?? '전체'} 예산 사용률 ${rate}%`}
        className={cn('overflow-hidden rounded-full bg-canvas', large ? 'h-3' : 'h-2')}
      >
        <div
          className={cn('h-full rounded-full', item.exceeded ? 'bg-expense' : warn ? 'bg-amber-500' : 'bg-accent-strong')}
          style={{ width: `${Math.min(rate, 100)}%` }}
        />
      </div>
      <p className={cn('mt-1.5 text-xs tabular-nums', item.exceeded ? 'font-semibold text-expense' : 'text-ink-muted')}>
        {item.exceeded
          ? `예산 초과 ${formatAmount(-item.remaining)} (${rate}%)`
          : `남은 예산 ${formatAmount(item.remaining)}${item.usageRate != null ? ` · ${rate}% 사용` : ''}`}
      </p>
    </div>
  )
}

function BudgetEditor({ book, month, data, onDone }: { book: Book; month: string; data: BudgetData; onDone: () => void }) {
  const queryClient = useQueryClient()
  const categories = useCategories(book.id)
  const [total, setTotal] = useState(data.total ? data.total.amount.toLocaleString('ko-KR') : '')
  const [values, setValues] = useState<Map<number, string>>(
    () => new Map(data.categories.map((c) => [c.categoryId!, c.amount.toLocaleString('ko-KR')])),
  )

  const save = useMutation({
    mutationFn: () =>
      budgetsApi.save(book.id, {
        month,
        total: parseWon(total),
        categories: [...values.entries()]
          .map(([categoryId, v]) => ({ categoryId, amount: parseWon(v) }))
          .filter((c): c is { categoryId: number; amount: number } => c.amount != null),
      }),
    onSuccess: (d) => {
      queryClient.setQueryData(['budgets', book.id, month], d)
      onDone()
    },
  })

  const onSubmit = (event: FormEvent) => {
    event.preventDefault()
    save.mutate()
  }
  const won = (v: string) => { const n = parseWon(v); return n == null ? '' : n.toLocaleString('ko-KR') }
  // 숨긴 기본 카테고리는 이미 예산을 잡아 둔 경우에만 보여 준다 (D-40)
  const expenseCategories = categoryTree(categories.data ?? [], 'EXPENSE')
    .flatMap((n) => [n, ...n.children].map((c) => ({ ...c, label: c.parentId ? `${n.name} › ${c.name}` : c.name })))
    .filter((c) => !c.hidden || values.has(c.id))

  return (
    <form onSubmit={onSubmit}>
      <Card title={`${formatMonth(month)} 예산 설정`}>
        {save.error && <div className="mb-4"><FormAlert>{toApiError(save.error).message}</FormAlert></div>}
        <MoneyInput label="월 전체 예산" value={total} onChange={(v) => setTotal(won(v))} />
        <h3 className="mt-6 mb-2 text-sm font-semibold">카테고리 예산 <span className="font-normal text-ink-subtle">(비워 두면 설정 안 함)</span></h3>
        {categories.isPending && <LoadingState lines={3} />}
        <div className="grid gap-3 sm:grid-cols-2">
          {expenseCategories.map((c) => (
            <MoneyInput
              key={c.id}
              label={c.label}
              value={values.get(c.id) ?? ''}
              onChange={(v) => setValues((prev) => {
                const next = new Map(prev)
                const formatted = won(v)
                if (formatted) next.set(c.id, formatted)
                else next.delete(c.id)
                return next
              })}
            />
          ))}
        </div>
        <div className="mt-6 flex justify-end gap-2">
          <Button variant="ghost" onClick={onDone}>취소</Button>
          <Button type="submit" disabled={save.isPending}>{save.isPending ? '저장 중…' : '저장'}</Button>
        </div>
      </Card>
    </form>
  )
}

function MoneyInput({ label, value, onChange }: { label: string; value: string; onChange: (v: string) => void }) {
  return (
    <label className="block text-sm">
      <span className="mb-1.5 block font-medium">{label}</span>
      <span className="flex items-center rounded-xl bg-surface px-3 ring-1 ring-line focus-within:ring-2 focus-within:ring-accent-strong">
        <input
          inputMode="numeric"
          value={value}
          onChange={(e) => onChange(e.target.value)}
          placeholder="0"
          className="h-11 w-full bg-transparent text-right text-base tabular-nums outline-none sm:text-sm"
        />
        <span className="ml-1.5 text-ink-muted">원</span>
      </span>
    </label>
  )
}
