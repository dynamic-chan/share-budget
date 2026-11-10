import { cn } from '@/lib/cn'
import { formatAmount, formatNetAmount, formatSignedAmount, type TransactionType } from '@/lib/format'

interface AmountProps {
  value: number | string
  /** 지정 시 수입/지출 색상과 +/− 부호 표시 */
  type?: TransactionType
  /** 수지(수입−지출)처럼 값 자체의 부호로 표시 */
  net?: boolean
  className?: string
}

/** 금액 표시 공통 컴포넌트 — 고정폭 숫자(tabular-nums)로 자릿수 정렬 */
export function Amount({ value, type, net, className }: AmountProps) {
  const n = typeof value === 'number' ? value : Number(value)

  let text = formatAmount(n)
  let color = 'text-ink'
  if (type) {
    text = formatSignedAmount(n, type)
    color = type === 'INCOME' ? 'text-income' : 'text-expense'
  } else if (net) {
    text = formatNetAmount(n)
    color = n > 0 ? 'text-income' : n < 0 ? 'text-expense' : 'text-ink'
  }

  return <span className={cn('font-num font-semibold tabular-nums tracking-tight', color, className)}>{text}</span>
}
