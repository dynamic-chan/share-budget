import type { ReactNode } from 'react'
import { Button } from './Button'
import { Icon } from './Icon'

/** 로딩 상태 — 스켈레톤 줄 */
export function LoadingState({ lines = 3, label = '불러오는 중' }: { lines?: number; label?: string }) {
  return (
    <div role="status" aria-live="polite" className="space-y-3 py-2">
      <span className="sr-only">{label}</span>
      {Array.from({ length: lines }, (_, i) => (
        <div key={i} className="h-4 animate-pulse rounded-md bg-line/70" style={{ width: `${90 - i * 15}%` }} />
      ))}
    </div>
  )
}

/** 빈 데이터 상태 */
export function EmptyState({
  title,
  description,
  action,
}: {
  title: string
  description?: string
  action?: ReactNode
}) {
  return (
    <div className="flex flex-col items-center px-4 py-10 text-center">
      <span className="mb-3 grid size-12 place-items-center rounded-full bg-canvas text-ink-subtle">
        <Icon name="inbox" />
      </span>
      <p className="font-semibold text-ink">{title}</p>
      {description && <p className="mt-1 text-sm text-ink-muted">{description}</p>}
      {action && <div className="mt-5">{action}</div>}
    </div>
  )
}

/** 오류 상태 — 사용자 친화 메시지 + 다시 시도 */
export function ErrorState({
  title = '정보를 불러오지 못했어요',
  message,
  onRetry,
}: {
  title?: string
  message?: string
  onRetry?: () => void
}) {
  return (
    <div role="alert" className="flex flex-col items-center px-4 py-10 text-center">
      <span className="mb-3 grid size-12 place-items-center rounded-full bg-expense-soft text-expense">
        <Icon name="alert" />
      </span>
      <p className="font-semibold text-ink">{title}</p>
      {message && <p className="mt-1 text-sm text-ink-muted">{message}</p>}
      {onRetry && (
        <Button variant="secondary" className="mt-5" onClick={onRetry}>
          다시 시도
        </Button>
      )}
    </div>
  )
}
