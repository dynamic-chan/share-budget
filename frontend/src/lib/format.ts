export type TransactionType = 'INCOME' | 'EXPENSE'

const wonFormatter = new Intl.NumberFormat('ko-KR', { maximumFractionDigits: 0 })

function toNumber(value: number | string): number {
  return typeof value === 'number' ? value : Number(value)
}

/** 12345 → "12,345원" (MVP 는 KRW 단일 통화, D-11) */
export function formatAmount(value: number | string): string {
  return `${wonFormatter.format(toNumber(value))}원`
}

/** 수입 "+12,345원" / 지출 "−12,345원" — 색상에만 의존하지 않도록 부호를 함께 표시 */
export function formatSignedAmount(value: number | string, type: TransactionType): string {
  const sign = type === 'INCOME' ? '+' : '−'
  return `${sign}${formatAmount(Math.abs(toNumber(value)))}`
}

/** 12345 → "12,345" (단위 없이 숫자만 — 달력 칸처럼 좁은 곳) */
export function formatNumber(value: number | string): string {
  return wonFormatter.format(toNumber(value))
}

const compactFormatter = new Intl.NumberFormat('ko-KR', { notation: 'compact', maximumFractionDigits: 1 })

/** 달력 칸처럼 좁은 곳: 12,500 → "1.3만" */
export function formatCompact(value: number): string {
  return compactFormatter.format(value)
}

const dateFormatter =new Intl.DateTimeFormat('ko-KR', { year: 'numeric', month: 'long', day: 'numeric' })

/** ISO 일시 → "2026년 11월 9일" (한국 시간) */
export function formatDate(iso: string): string {
  return dateFormatter.format(new Date(iso))
}

/** 만료까지 남은 기간 → "3일 남음" / "오늘 만료" */
export function formatRemaining(iso: string, now = Date.now()): string {
  const days = Math.floor((new Date(iso).getTime() - now) / 86_400_000)
  if (days < 0) return '만료됨'
  if (days === 0) return '오늘 만료'
  return `${days}일 남음`
}

/** 수지(수입 − 지출) 처럼 부호가 값에 포함된 금액 */
export function formatNetAmount(value: number | string): string {
  const n = toNumber(value)
  if (n === 0) return formatAmount(0)
  return `${n > 0 ? '+' : '−'}${formatAmount(Math.abs(n))}`
}
