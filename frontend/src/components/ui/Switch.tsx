import { useId, type ReactNode } from 'react'
import { cn } from '@/lib/cn'

/** 켜고 끄는 스위치 (role="switch"). 글자 라벨을 함께 둬 색만으로 상태를 전달하지 않는다 */
export function Switch({ checked, onChange, label, description, className }: {
  checked: boolean
  onChange: (checked: boolean) => void
  label: ReactNode
  description?: ReactNode
  className?: string
}) {
  const id = useId()
  return (
    <div className={cn('flex items-center justify-between gap-3', className)}>
      <span className="min-w-0">
        <label htmlFor={id} className="block cursor-pointer text-sm font-medium">{label}</label>
        {description && <span className="block text-xs text-ink-muted">{description}</span>}
      </span>
      <button
        id={id}
        type="button"
        role="switch"
        aria-checked={checked}
        onClick={() => onChange(!checked)}
        className={cn(
          'relative inline-flex h-7 w-12 shrink-0 cursor-pointer items-center rounded-full transition-colors focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-accent-strong',
          checked ? 'bg-accent' : 'bg-line',
        )}
      >
        <span
          aria-hidden="true"
          className={cn(
            'inline-block size-5 rounded-full bg-surface shadow-sm transition-transform',
            checked ? 'translate-x-6' : 'translate-x-1',
          )}
        />
      </button>
    </div>
  )
}
