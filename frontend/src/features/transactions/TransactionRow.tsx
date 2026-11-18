import { Link } from 'react-router'
import type { TransactionListItem } from '@/api/transactions'
import { Amount } from '@/components/ui/Amount'
import { Badge } from '@/components/ui/Badge'
import { Icon } from '@/components/ui/Icon'
import { categoryColor } from '@/lib/categoryColor'

/** 거래 목록 한 줄. 공유 가계부에서는 결제자를 함께 보여준다. */
export function TransactionRow({ bookId, item, shared }: { bookId: number; item: TransactionListItem; shared: boolean }) {
  const color = item.category ? categoryColor(item.category.name, item.category.color) : 'var(--color-ink-subtle)'
  const meta = [item.category?.name ?? '미분류', shared ? `${item.payerNickname} 결제` : null, item.paymentMethodName]
    .filter(Boolean)
    .join(' · ')

  return (
    <Link
      to={`/books/${bookId}/transactions/${item.id}`}
      className="flex min-h-16 items-center gap-3 rounded-xl px-2 py-2.5 transition-colors hover:bg-canvas active:bg-accent-soft"
    >
      <span
        aria-hidden="true"
        className="grid size-10 shrink-0 place-items-center rounded-full text-sm font-bold text-white"
        style={{ backgroundColor: color }}
      >
        {(item.category?.name ?? item.title).slice(0, 1)}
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
    </Link>
  )
}
