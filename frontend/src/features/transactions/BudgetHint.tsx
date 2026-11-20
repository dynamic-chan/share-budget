import { useQuery } from '@tanstack/react-query'
import type { Book } from '@/api/books'
import { budgetsApi, type BudgetItem } from '@/api/settlements'
import type { Category, Transaction, TransactionType, Visibility } from '@/api/transactions'
import { cn } from '@/lib/cn'
import { formatAmount } from '@/lib/format'
import { queryKeys } from '@/lib/queryKeys'

interface Props {
  book: Book
  categories: Category[]
  type: TransactionType
  visibility: Visibility
  date: string
  categoryId: number | null
  /** 이 거래 금액 (아직 없으면 null) */
  amount: number | null
  /** 이 거래에서 내 부담액 (공유 지출, 계산할 수 없으면 null) */
  myShare: number | null
  myId: number
  /** 수정 중인 거래 — 이미 사용액에 들어가 있으면 빼고 계산한다 */
  existing?: Transaction
}

const remain = (v: number) => (v < 0 ? `${formatAmount(-v)} 초과` : formatAmount(v))

interface Line {
  key: string
  label: string
  /** 이 거래를 빼고 남은 예산 */
  before: number
  /** 이 거래 후 남은 예산 (금액 입력 전이면 null) */
  after: number | null
}

/**
 * 거래 등록·수정 화면의 남은 예산 안내 (D-41). 넘어도 저장은 막지 않는다.
 * 예산 사용액은 통계와 같은 범위라 공유 가계부의 나만 보기 거래는 들어가지 않는다 (D-28).
 */
export function BudgetHint({ book, categories, type, visibility, date, categoryId, amount, myShare, myId, existing }: Props) {
  const shared = book.type === 'SHARED'
  const month = /^\d{4}-\d{2}-\d{2}$/.test(date) ? date.slice(0, 7) : null
  const budget = useQuery({
    queryKey: queryKeys.budget(book.id, month ?? ''),
    queryFn: () => budgetsApi.get(book.id, month!),
    enabled: type === 'EXPENSE' && month != null,
  })
  if (type !== 'EXPENSE' || !budget.data) return null
  const data = budget.data
  if (!data.total && data.categories.length === 0 && data.members.length === 0) return null

  if (shared && visibility === 'PRIVATE') {
    return <p className="rounded-xl bg-canvas px-3 py-2.5 text-xs text-ink-muted">나만 보기 거래는 예산 사용액에 들어가지 않아요.</p>
  }

  // 수정 중인 거래가 이미 이 달 사용액에 들어가 있으면 빼고 계산
  const counted = existing && existing.type === 'EXPENSE' && (!shared || existing.visibility === 'BOOK')
    && existing.transactionDate.slice(0, 7) === month
  const old = counted ? existing : undefined
  const oldTop = old?.category ? (old.category.parentId ?? old.category.id) : null
  const oldMyShare = old ? (shared ? (old.shares.find((s) => s.userId === myId)?.amount ?? 0) : old.amount) : 0

  const lines: Line[] = []
  const add = (key: string, label: string, item: BudgetItem, excluded: number, thisAmount: number | null) => {
    const before = item.amount - (item.spent - excluded)
    lines.push({ key, label, before, after: thisAmount == null ? null : before - thisAmount })
  }

  const selected = categories.find((c) => c.id === categoryId)
  if (selected) {
    const top = selected.parentId != null ? categories.find((c) => c.id === selected.parentId) : selected
    if (selected.parentId != null) {
      const child = data.categories.find((c) => c.categoryId === selected.id)
      if (child) add('child', `${top?.name ?? ''} › ${selected.name}`, child, old?.category?.id === selected.id ? old.amount : 0, amount)
    }
    const topBudget = top && data.categories.find((c) => c.categoryId === top.id)
    if (top && topBudget) add('top', top.name, topBudget, oldTop === top.id ? old!.amount : 0, amount)
  }
  if (data.total) add('total', '이번 달 전체', data.total, old?.amount ?? 0, amount)
  const mine = shared ? data.members.find((m) => m.memberId === myId) : undefined
  if (mine) add('me', '내 예산 (내 부담액)', mine, oldMyShare, myShare)

  if (lines.length === 0) return null
  const over = lines.filter((l) => (l.after ?? l.before) < 0)

  return (
    <div className="rounded-xl bg-canvas p-3" aria-live="polite">
      <p className="mb-2 text-xs font-medium text-ink-muted">
        {Number(month!.slice(5))}월 남은 예산{data.inherited ? ' (이어지는 예산)' : ''}
      </p>
      <ul className="space-y-1.5">
        {lines.map((l) => {
          const value = l.after ?? l.before
          return (
            <li key={l.key} className="flex items-baseline justify-between gap-3 text-sm">
              <span className="min-w-0 truncate text-ink-muted">{l.label}</span>
              <span className={cn('shrink-0 tabular-nums', value < 0 ? 'font-semibold text-expense' : 'text-ink')}>
                {l.after != null && l.after !== l.before && <span className="mr-1 text-xs text-ink-subtle">{remain(l.before)} →</span>}
                {remain(value)}
              </span>
            </li>
          )
        })}
      </ul>
      {over.length > 0 && (
        <p className="mt-2 text-xs text-expense">
          {over.map((l) => l.label).join(', ')} 예산을 넘어요. 저장은 할 수 있어요.
        </p>
      )}
    </div>
  )
}
