import { Link } from 'react-router'
import type { TransactionListItem } from '@/api/transactions'
import { Amount } from '@/components/ui/Amount'
import { Badge } from '@/components/ui/Badge'
import { Icon } from '@/components/ui/Icon'
import { categoryLabel, categoryTone } from '@/lib/categoryColor'
import { cn } from '@/lib/cn'

/** 여러 건 고르기 모드 (D-46). disabledReason 이 있으면 고를 수 없다 */
export interface RowSelection {
  checked: boolean
  disabledReason?: string
  onToggle: () => void
}

/** 거래 목록 한 줄. 공유 가계부에서는 결제자를 함께 보여준다. select 가 있으면 링크 대신 체크 줄로 바뀐다 */
export function TransactionRow({
  bookId,
  item,
  shared,
  select,
}: {
  bookId: number
  item: TransactionListItem
  shared: boolean
  select?: RowSelection
}) {
  const color = categoryTone(item.category)
  const meta = [categoryLabel(item.category), shared ? `${item.payerNickname} 결제` : null, item.paymentMethodName]
    .filter(Boolean)
    .join(' · ')

  const body = (
    <>
      <span
        aria-hidden="true"
        className="grid size-10 shrink-0 place-items-center rounded-full text-sm font-bold text-white"
        style={{ backgroundColor: color }}
      >
        {(item.category?.parentName ?? item.category?.name ?? item.title).slice(0, 1)}
      </span>
      <span className="min-w-0 flex-1">
        <span className="flex items-center gap-1.5">
          <span className="truncate font-medium">{item.title}</span>
          {shared && item.visibility === 'PRIVATE' && <Badge tone="personal">나만 보기</Badge>}
          {item.imported && (
            <span title="명세서에서 가져옴" aria-label="명세서에서 가져옴" className="text-ink-subtle">
              <Icon name="upload" size={14} />
            </span>
          )}
          {item.locked && (
            <span title="정산에 포함됨" aria-label="정산에 포함됨" className="text-ink-subtle">
              <Icon name="swap" size={14} />
            </span>
          )}
        </span>
        <span className="block truncate text-xs text-ink-muted">{meta}</span>
      </span>
      <Amount value={item.amount} type={item.type} className="shrink-0 text-[15px]" />
    </>
  )

  if (select) {
    const disabled = !!select.disabledReason
    return (
      <label
        className={cn(
          'flex min-h-16 items-center gap-3 rounded-xl px-2 py-2.5 transition-colors',
          disabled ? 'opacity-50' : 'cursor-pointer hover:bg-canvas',
          select.checked && 'bg-accent-soft hover:bg-accent-soft',
        )}
        title={select.disabledReason}
      >
        <input
          type="checkbox"
          checked={select.checked}
          disabled={disabled}
          onChange={select.onToggle}
          aria-describedby={disabled ? `tx-${item.id}-why` : undefined}
          className="size-5 shrink-0 accent-accent"
        />
        {body}
        {disabled && <span id={`tx-${item.id}-why`} className="sr-only">{select.disabledReason}</span>}
      </label>
    )
  }

  return (
    <Link
      to={`/books/${bookId}/transactions/${item.id}`}
      className="flex min-h-16 items-center gap-3 rounded-xl px-2 py-2.5 transition-colors hover:bg-canvas active:bg-accent-soft"
    >
      {body}
    </Link>
  )
}
