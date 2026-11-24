import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState, type FormEvent, type ReactNode } from 'react'
import { Link, useSearchParams } from 'react-router'
import { toApiError } from '@/api/client'
import { budgetsApi, type BudgetData, type BudgetItem } from '@/api/settlements'
import type { Book } from '@/api/books'
import { PageHeader } from '@/components/layout/PageHeader'
import { Button } from '@/components/ui/Button'
import { Card } from '@/components/ui/Card'
import { ConfirmDialog } from '@/components/ui/ConfirmDialog'
import { FormAlert } from '@/components/ui/FormAlert'
import { MonthNavigator } from '@/components/ui/MonthNavigator'
import { EmptyState, ErrorState, LoadingState } from '@/components/ui/StateViews'
import { useScopedBook } from '@/features/books/hooks'
import { useCategories, useMembers } from '@/features/transactions/hooks'
import { categoryTree } from '@/lib/categoryTree'
import { cn } from '@/lib/cn'
import { formatMonth, isValidMonth, thisMonth } from '@/lib/date'
import { formatAmount } from '@/lib/format'
import { queryKeys } from '@/lib/queryKeys'
import { parseWon } from '@/lib/shares'

/**
 * 예산 관리 (/books/:bookId/budgets) — 공유 가계부는 공유 지출 기준 (D-03), 설정은 관리자.
 * 예산은 정한 달부터 다음에 정한 달 전까지 매달 이어진다 (D-41).
 */
export function BudgetsPage() {
  const book = useScopedBook()
  const [params, setParams] = useSearchParams()
  const month = isValidMonth(params.get('month')) ? params.get('month')! : thisMonth()
  const [editing, setEditing] = useState(false)
  const budget = useQuery({ queryKey: queryKeys.budget(book.id, month), queryFn: () => budgetsApi.get(book.id, month) })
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

/** 저장·지우기 후: 이 달은 바로 반영, 이어받는 다른 달은 다시 불러온다 */
function useApplyBudget(bookId: number, month: string) {
  const queryClient = useQueryClient()
  return (data: BudgetData) => {
    queryClient.setQueryData(queryKeys.budget(bookId, month), data)
    void queryClient.invalidateQueries({ queryKey: ['budgets', bookId], predicate: (q) => q.queryKey[2] !== month })
  }
}

function hasItems(data: BudgetData) {
  return !!data.total || data.categories.length > 0 || data.members.length > 0
}

function BudgetView({ book, month, data, onEdit }: { book: Book; month: string; data: BudgetData; onEdit: () => void }) {
  const isAdmin = book.myRole === 'ADMIN'
  const apply = useApplyBudget(book.id, month)
  const [confirm, setConfirm] = useState<'stop' | 'reset' | null>(null)
  const stop = useMutation({
    mutationFn: () => budgetsApi.save(book.id, { month, total: null, categories: [], members: [] }),
    onSuccess: (d) => { apply(d); setConfirm(null) },
  })
  const reset = useMutation({
    mutationFn: () => budgetsApi.reset(book.id, month),
    onSuccess: (d) => { apply(d); setConfirm(null) },
  })
  const own = data.sourceMonth === month
  const pending = stop.isPending || reset.isPending
  const error = stop.error ?? reset.error

  const dialogs = (
    <>
      <ConfirmDialog
        open={confirm === 'stop'}
        title={`${formatMonth(month)}부터 예산을 쓰지 않을까요?`}
        description="이 달과 이후 달에는 예산이 없어요. 지난 달 예산은 그대로 남아요."
        confirmLabel="예산 없음으로"
        pending={pending}
        onConfirm={() => stop.mutate()}
        onClose={() => setConfirm(null)}
      >
        {error && <FormAlert>{toApiError(error).message}</FormAlert>}
      </ConfirmDialog>
      <ConfirmDialog
        open={confirm === 'reset'}
        title={`${formatMonth(month)}에 정한 예산을 지울까요?`}
        description="이전에 정한 예산이 있으면 이 달부터 그 예산을 다시 이어서 써요."
        confirmLabel="지우기"
        pending={pending}
        onConfirm={() => reset.mutate()}
        onClose={() => setConfirm(null)}
      >
        {error && <FormAlert>{toApiError(error).message}</FormAlert>}
      </ConfirmDialog>
    </>
  )

  if (!hasItems(data)) {
    const stopped = data.sourceMonth != null
    return (
      <Card>
        <EmptyState
          title={stopped ? `${formatMonth(data.sourceMonth!)}부터 예산을 쓰지 않아요` : `${formatMonth(month)} 예산이 없어요`}
          description={`이번 달 지출 ${formatAmount(data.totalSpent)}${isAdmin ? ' · 예산을 정하면 다음에 바꿀 때까지 매달 이어져요' : ''}`}
          action={isAdmin && (
            <div className="flex flex-wrap justify-center gap-2">
              <Button onClick={onEdit}>예산 설정</Button>
              {own && <Button variant="secondary" onClick={() => setConfirm('reset')}>이전 예산 다시 따르기</Button>}
            </div>
          )}
        />
        {dialogs}
      </Card>
    )
  }

  return (
    <div className="space-y-4">
      <SourceNote data={data} month={month} isAdmin={isAdmin} />
      <div className="grid items-start gap-4 lg:grid-cols-2">
        <div className="space-y-4">
          <Card title="월 전체 예산">
            {data.total ? <BudgetBar label="전체" item={data.total} large /> : <p className="text-sm text-ink-muted">월 전체 예산 없음 · 이번 달 지출 {formatAmount(data.totalSpent)}</p>}
            {data.total && <SplitNote label="카테고리 예산 합계" sum={sumAmounts(data.categories.filter((c) => c.parentId == null))} whole={data.total.amount} restLabel="카테고리 미지정 몫" />}
          </Card>
          {data.members.length > 0 && <MemberBudgets book={book} items={data.members} />}
        </div>
        <CategoryBudgets book={book} month={month} items={data.categories} />
      </div>
      {isAdmin && (
        <div className="flex flex-wrap justify-end gap-2">
          {own && <Button variant="ghost" onClick={() => setConfirm('reset')}>이 달 설정 지우기</Button>}
          <Button variant="ghost" onClick={() => setConfirm('stop')}>이번 달부터 예산 없음</Button>
        </div>
      )}
      {dialogs}
    </div>
  )
}

function SourceNote({ data, month, isAdmin }: { data: BudgetData; month: string; isAdmin: boolean }) {
  if (!data.sourceMonth) return null
  return (
    <p className="rounded-xl bg-accent-soft px-4 py-3 text-sm text-accent-strong">
      {data.inherited
        ? `${formatMonth(data.sourceMonth)}에 정한 예산을 이어서 쓰고 있어요.${isAdmin ? ` 바꾸면 ${formatMonth(month)}부터 적용돼요.` : ''}`
        : `${formatMonth(month)}에 정한 예산이에요. 다음에 바꿀 때까지 매달 이어져요.`}
    </p>
  )
}

function MemberBudgets({ book, items }: { book: Book; items: BudgetItem[] }) {
  const members = useMembers(book.id)
  const me = members.data?.find((m) => m.me)?.userId
  return (
    <Card title="구성원별 예산">
      <p className="-mt-1 mb-4 text-xs text-ink-muted">함께 보는 지출 중 각자 부담한 금액 기준이에요.</p>
      <ul className="space-y-4">
        {items.map((m) => (
          <li key={m.budgetId}><BudgetBar label={`${m.memberName}${m.memberId === me ? ' (나)' : ''}`} item={m} /></li>
        ))}
      </ul>
    </Card>
  )
}

/** 최상위 예산 아래에 세부 항목 사용액·세부 항목 예산을 묶어 보여 준다 */
function CategoryBudgets({ book, month, items }: { book: Book; month: string; items: BudgetItem[] }) {
  const tops = new Set(items.filter((c) => c.parentId == null).map((c) => c.categoryId))
  const childBudgets = new Map(items.filter((c) => c.parentId != null).map((c) => [c.categoryId!, c]))
  const shown = items.filter((c) => c.parentId == null || !tops.has(c.parentId))
  const txHref = (categoryId: number) => `/books/${book.id}/transactions?month=${month}&category=${categoryId}`

  return (
    <Card title="카테고리 예산">
      {shown.length === 0 ? (
        <p className="text-sm text-ink-muted">카테고리 예산이 없어요.</p>
      ) : (
        <ul className="space-y-5">
          {shown.map((c) => {
            const nested = items.filter((s) => s.parentId != null && s.parentId === c.categoryId)
            const extra = nested.filter((s) => !c.breakdown.some((p) => p.categoryId === s.categoryId))
            const count = c.breakdown.length + extra.length
            return (
              <li key={c.budgetId}>
                <BudgetBar label={c.categoryName ?? ''} item={c} href={txHref(c.categoryId!)} />
                {nested.length > 0 && <SplitNote label="세부 예산 합계" sum={sumAmounts(nested)} whole={c.amount} restLabel="세부 미지정 몫" />}
                {count > 0 && (
                  <details className="group mt-2" open={nested.length > 0}>
                    <summary className="inline-flex h-8 cursor-pointer list-none items-center gap-1 rounded-lg px-1 text-xs font-medium text-ink-muted hover:text-ink [&::-webkit-details-marker]:hidden">
                      <span className="transition-transform group-open:rotate-90" aria-hidden="true">›</span>
                      세부 항목별 {count}개
                    </summary>
                    <ul className="mt-2 ml-3 space-y-3 border-l border-line pl-3">
                      {c.breakdown.map((p) => {
                        const own = p.categoryId !== c.categoryId ? childBudgets.get(p.categoryId) : undefined
                        return (
                          <li key={`${p.categoryId}-${p.name}`}>
                            {own ? (
                              <BudgetBar label={p.name} item={own} href={txHref(p.categoryId)} />
                            ) : (
                              <SpentRow name={p.name} count={p.count} spent={p.spent}
                                href={p.categoryId !== c.categoryId ? txHref(p.categoryId) : undefined} />
                            )}
                          </li>
                        )
                      })}
                      {extra.map((s) => (
                        <li key={s.budgetId}><BudgetBar label={childName(s)} item={s} href={txHref(s.categoryId!)} /></li>
                      ))}
                    </ul>
                  </details>
                )}
              </li>
            )
          })}
        </ul>
      )}
    </Card>
  )
}

const sumAmounts = (items: BudgetItem[]) => items.reduce((acc, i) => acc + i.amount, 0)

/** 상위(전체) 예산 = 하위 예산 합계 + 여유분 (D-45) */
function SplitNote({ label, sum, whole, restLabel }: { label: string; sum: number; whole: number; restLabel: string }) {
  if (sum <= 0) return null
  return (
    <p className="mt-1 text-xs tabular-nums text-ink-muted">
      {label} {formatAmount(sum)}{whole > sum ? ` · ${restLabel} ${formatAmount(whole - sum)}` : ''}
    </p>
  )
}

/** "식비 › 외식" → "외식" */
function childName(item: BudgetItem) {
  const name = item.categoryName ?? ''
  return name.includes(' › ') ? name.slice(name.indexOf(' › ') + 3) : name
}

function SpentRow({ name, count, spent, href }: { name: string; count: number; spent: number; href?: string }) {
  const body = (
    <>
      <span className="truncate">{name} <span className="text-xs text-ink-subtle">· {count}건</span></span>
      <span className="shrink-0 font-medium tabular-nums">{formatAmount(spent)}</span>
    </>
  )
  return href ? (
    <Link to={href} className="flex items-baseline justify-between gap-3 rounded-lg text-sm hover:text-accent-strong">{body}</Link>
  ) : (
    <div className="flex items-baseline justify-between gap-3 text-sm">{body}</div>
  )
}

function BudgetBar({ label, item, large, href }: { label: string; item: BudgetItem; large?: boolean; href?: string }) {
  const rate = item.usageRate ?? (item.spent > 0 ? 100 : 0)
  const warn = !item.exceeded && rate >= 80
  return (
    <div>
      {/* 좁은 화면에서 이름과 금액이 한 줄에 다 안 들어가면 금액을 다음 줄로 (이름을 한두 글자로 줄이지 않게) */}
      <div className="mb-1.5 flex flex-wrap items-baseline justify-between gap-x-3 gap-y-0.5">
        {href ? (
          <Link to={href} className={cn('min-w-0 truncate font-semibold hover:text-accent-strong', large && 'text-lg')}>{label}</Link>
        ) : (
          <span className={cn('min-w-0 truncate font-semibold', large && 'text-lg')}>{label}</span>
        )}
        <span className="ml-auto shrink-0 whitespace-nowrap text-sm tabular-nums text-ink-muted">
          {formatAmount(item.spent)} / {formatAmount(item.amount)}
        </span>
      </div>
      <div
        role="progressbar"
        aria-valuemin={0}
        aria-valuemax={100}
        aria-valuenow={Math.min(rate, 100)}
        aria-label={`${label} 예산 사용률 ${rate}%`}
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

const won = (v: string) => { const n = parseWon(v); return n == null ? '' : n.toLocaleString('ko-KR') }
const setOrDelete = (prev: Map<number, string>, id: number, v: string) => {
  const next = new Map(prev)
  const formatted = won(v)
  if (formatted) next.set(id, formatted)
  else next.delete(id)
  return next
}

function BudgetEditor({ book, month, data, onDone }: { book: Book; month: string; data: BudgetData; onDone: () => void }) {
  const shared = book.type === 'SHARED'
  const apply = useApplyBudget(book.id, month)
  const categories = useCategories(book.id)
  const members = useMembers(book.id, shared)
  const [total, setTotal] = useState(data.total ? data.total.amount.toLocaleString('ko-KR') : '')
  const [values, setValues] = useState<Map<number, string>>(
    () => new Map(data.categories.map((c) => [c.categoryId!, c.amount.toLocaleString('ko-KR')])),
  )
  const [memberValues, setMemberValues] = useState<Map<number, string>>(
    () => new Map(data.members.map((m) => [m.memberId!, m.amount.toLocaleString('ko-KR')])),
  )

  const save = useMutation({
    mutationFn: () => {
      const activeIds = new Set((members.data ?? []).map((m) => m.userId))
      return budgetsApi.save(book.id, {
        month,
        total: parseWon(total),
        categories: [...values.entries()]
          .map(([categoryId, v]) => ({ categoryId, amount: parseWon(v) }))
          .filter((c): c is { categoryId: number; amount: number } => c.amount != null),
        // 지금 구성원만 (나간 구성원의 이전 예산은 저장할 때 빠진다)
        members: shared
          ? [...memberValues.entries()]
            .filter(([userId]) => activeIds.has(userId))
            .map(([userId, v]) => ({ userId, amount: parseWon(v) }))
            .filter((m): m is { userId: number; amount: number } => m.amount != null)
          : [],
      })
    },
    onSuccess: (d) => {
      apply(d)
      onDone()
    },
  })

  const onSubmit = (event: FormEvent) => {
    event.preventDefault()
    save.mutate()
  }
  // 숨긴 기본 카테고리는 이미 예산을 잡아 둔 경우에만 보여 준다 (D-40)
  const tree = categoryTree(categories.data ?? [], 'EXPENSE')
    .map((n) => ({ ...n, children: n.children.filter((c) => !c.hidden || values.has(c.id)) }))
    .filter((n) => !n.hidden || values.has(n.id) || n.children.length > 0)
  const setCategory = (id: number) => (v: string) => setValues((prev) => setOrDelete(prev, id, v))

  // 상위 = 세부 합계 + 여유분, 월 전체 = 카테고리 합계 + 여유분 (D-45). 비우면 합계로 정해진다
  const amountOf = (id: number) => parseWon(values.get(id) ?? '')
  const links = new Map(tree.map((n) => {
    const childSum = n.children.reduce((acc, c) => acc + (amountOf(c.id) ?? 0), 0)
    const own = amountOf(n.id)
    return [n.id, { childSum, own, effective: own ?? (childSum > 0 ? childSum : null) }]
  }))
  const topSum = [...links.values()].reduce((acc, l) => acc + (l.effective ?? 0), 0)
  const totalValue = parseWon(total)
  const overParents = tree.filter((n) => { const l = links.get(n.id)!; return l.own != null && l.childSum > l.own })
  const overTotal = totalValue != null && topSum > totalValue
  const invalid = overParents.length > 0 || overTotal

  return (
    <form onSubmit={onSubmit}>
      <Card title={`${formatMonth(month)}부터 적용할 예산`}>
        <p className="-mt-1 mb-5 text-xs text-ink-muted">다음에 예산을 바꾸는 달 전까지 매달 이어져요. 비워 둔 칸은 예산을 정하지 않아요.</p>
        {save.error && <div className="mb-4"><FormAlert>{toApiError(save.error).message}</FormAlert></div>}
        <MoneyInput label="월 전체 예산" value={total} onChange={(v) => setTotal(won(v))}
          placeholder={topSum > 0 ? topSum.toLocaleString('ko-KR') : undefined} />
        <LinkNote sum={topSum} own={totalValue} sumLabel="카테고리 예산 합계" restLabel="카테고리 미지정 몫" ownLabel="월 전체 예산" />

        {shared && (
          <EditorSection title="구성원별 예산" note="각자 부담한 금액 기준">
            {members.isPending && <LoadingState lines={2} />}
            {members.isError && <ErrorState message={toApiError(members.error).message} onRetry={() => void members.refetch()} />}
            <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
              {members.data?.map((m) => (
                <MoneyInput
                  key={m.userId}
                  label={`${m.nickname}${m.me ? ' (나)' : ''}`}
                  value={memberValues.get(m.userId) ?? ''}
                  onChange={(v) => setMemberValues((prev) => setOrDelete(prev, m.userId, v))}
                />
              ))}
            </div>
          </EditorSection>
        )}

        <EditorSection title="카테고리 예산" note="상위 예산은 세부 예산 합계 이상, 세부 항목 지출까지 포함">
          {categories.isPending && <LoadingState lines={3} />}
          {categories.isError && <ErrorState message={toApiError(categories.error).message} onRetry={() => void categories.refetch()} />}
          <ul className="space-y-4">
            {tree.map((n) => (
              <li key={n.id}>
                <MoneyInput label={n.name} value={values.get(n.id) ?? ''} onChange={setCategory(n.id)}
                  placeholder={links.get(n.id)!.childSum > 0 ? links.get(n.id)!.childSum.toLocaleString('ko-KR') : undefined} />
                {n.children.length > 0 && (
                  <div className="mt-3 ml-3 border-l border-line pl-3">
                    <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
                      {n.children.map((c) => (
                        <MoneyInput key={c.id} label={c.name} small value={values.get(c.id) ?? ''} onChange={setCategory(c.id)} />
                      ))}
                    </div>
                    <LinkNote sum={links.get(n.id)!.childSum} own={links.get(n.id)!.own} sumLabel="세부 예산 합계" restLabel="세부 미지정 몫" ownLabel={`${n.name} 예산`} />
                  </div>
                )}
              </li>
            ))}
          </ul>
        </EditorSection>

        <div className="mt-6 flex justify-end gap-2">
          <Button variant="ghost" onClick={onDone}>취소</Button>
          <Button type="submit" disabled={save.isPending || invalid || (shared && members.isPending)}>{save.isPending ? '저장 중…' : '저장'}</Button>
        </div>
      </Card>
    </form>
  )
}

/** 입력 중 합계 안내: 비우면 합계로, 크게 정하면 여유분, 합계가 더 크면 저장 불가 (D-45) */
function LinkNote({ sum, own, sumLabel, restLabel, ownLabel }: { sum: number; own: number | null; sumLabel: string; restLabel: string; ownLabel: string }) {
  if (sum <= 0) return null
  if (own == null) {
    return <p className="mt-2 text-xs tabular-nums text-ink-muted">비워 두면 {sumLabel} {formatAmount(sum)}으로 정해요.</p>
  }
  if (sum > own) {
    return (
      <p role="alert" className="mt-2 text-xs font-semibold tabular-nums text-expense">
        {sumLabel} {formatAmount(sum)}이 {ownLabel}보다 {formatAmount(sum - own)} 커요. 저장하려면 맞춰 주세요.
      </p>
    )
  }
  return (
    <p className="mt-2 text-xs tabular-nums text-ink-muted">
      {sumLabel} {formatAmount(sum)}{own > sum ? ` · ${restLabel} ${formatAmount(own - sum)}` : ''}
    </p>
  )
}

function EditorSection({ title, note, children }: { title: string; note: string; children: ReactNode }) {
  return (
    <section className="mt-6">
      <h3 className="mb-2 text-sm font-semibold">{title} <span className="font-normal text-ink-subtle">({note})</span></h3>
      {children}
    </section>
  )
}

function MoneyInput({ label, value, onChange, small, placeholder }: {
  label: string; value: string; onChange: (v: string) => void; small?: boolean; placeholder?: string
}) {
  return (
    <label className="block text-sm">
      <span className={cn('mb-1.5 block', small ? 'text-ink-muted' : 'font-medium')}>{label}</span>
      <span className="flex items-center rounded-xl bg-surface px-3 ring-1 ring-line focus-within:ring-2 focus-within:ring-accent-strong">
        <input
          inputMode="numeric"
          value={value}
          onChange={(e) => onChange(e.target.value)}
          placeholder={placeholder ?? '0'}
          className="h-11 w-full bg-transparent text-right text-base tabular-nums outline-none sm:text-sm"
        />
        <span className="ml-1.5 text-ink-muted">원</span>
      </span>
    </label>
  )
}
