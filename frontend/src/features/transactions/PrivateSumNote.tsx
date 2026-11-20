import { Badge } from '@/components/ui/Badge'
import { cn } from '@/lib/cn'
import { formatSignedAmount } from '@/lib/format'

/**
 * 공유 가계부의 내 ‘나만 보기’ 거래 금액 안내 (D-28·D-42).
 * 홈 카드·통계는 기본으로 공개 거래만, 달력은 내 나만 보기 거래까지 더하므로 두 숫자가 왜 다른지 본인에게만 알려 준다.
 * - excluded: 이 합계에서 빠져 있음 (홈 공유 카드, 스위치 꺼짐)
 * - included: 이 합계에 들어 있음 (달력, 스위치 켠 홈 공유 카드)
 */
export function PrivateSumNote({ income, expense, mode, hint, className }: {
  income: number
  expense: number
  mode: 'excluded' | 'included'
  /** 끝에 덧붙일 짧은 안내 */
  hint?: string
  className?: string
}) {
  if (!(income > 0) && !(expense > 0)) return null
  const parts = [
    income > 0 && `수입 ${formatSignedAmount(income, 'INCOME')}`,
    expense > 0 && `지출 ${formatSignedAmount(expense, 'EXPENSE')}`,
  ].filter(Boolean).join(' · ')

  return (
    <p className={cn('flex flex-wrap items-center gap-x-1.5 gap-y-1 text-xs text-ink-muted', className)}>
      <Badge tone="personal">나만 보기</Badge>
      <span>{mode === 'excluded' ? '합계에서 빠진 금액' : '합계에 포함된 금액'}</span>
      <span className="font-semibold text-ink tabular-nums">{parts}</span>
      {hint && <span>· {hint}</span>}
    </p>
  )
}
