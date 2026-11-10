import { cn } from '@/lib/cn'

interface Option<T extends string> {
  value: T
  label: string
}

/** 2~4개 중 하나 고르기 (라디오 그룹). 터치 영역 44px */
export function SegmentedControl<T extends string>({
  label,
  options,
  value,
  onChange,
  className,
}: {
  label: string
  options: readonly Option<T>[]
  value: T
  onChange: (value: T) => void
  className?: string
}) {
  return (
    <div role="radiogroup" aria-label={label} className={cn('flex rounded-xl bg-canvas p-1 ring-1 ring-line', className)}>
      {options.map((o) => (
        <button
          key={o.value}
          type="button"
          role="radio"
          aria-checked={o.value === value}
          onClick={() => onChange(o.value)}
          className={cn(
            'h-9 flex-1 rounded-lg px-3 text-sm font-semibold transition-colors',
            o.value === value ? 'bg-surface text-ink shadow-card' : 'text-ink-muted hover:text-ink',
          )}
        >
          {o.label}
        </button>
      ))}
    </div>
  )
}
