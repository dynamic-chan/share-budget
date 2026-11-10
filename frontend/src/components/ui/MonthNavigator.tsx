import { addMonths, formatMonth, thisMonth } from '@/lib/date'
import { Icon } from './Icon'

export function MonthNavigator({ month, onChange }: { month: string; onChange: (month: string) => void }) {
  const isCurrent = month === thisMonth()
  return (
    <div className="flex items-center gap-1">
      <button
        type="button"
        aria-label="이전 달"
        onClick={() => onChange(addMonths(month, -1))}
        className="grid size-11 place-items-center rounded-xl text-ink-muted hover:bg-surface hover:text-ink"
      >
        <Icon name="chevronDown" className="rotate-90" />
      </button>
      <span className="min-w-28 text-center text-lg font-bold tabular-nums" aria-live="polite">
        {formatMonth(month)}
      </span>
      <button
        type="button"
        aria-label="다음 달"
        onClick={() => onChange(addMonths(month, 1))}
        className="grid size-11 place-items-center rounded-xl text-ink-muted hover:bg-surface hover:text-ink"
      >
        <Icon name="chevronDown" className="-rotate-90" />
      </button>
      {!isCurrent && (
        <button
          type="button"
          onClick={() => onChange(thisMonth())}
          className="ml-1 h-9 rounded-lg px-3 text-sm font-medium text-accent-strong ring-1 ring-line hover:bg-surface"
        >
          이번 달
        </button>
      )}
    </div>
  )
}
