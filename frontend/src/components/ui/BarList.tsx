import { formatAmount } from '@/lib/format'

export interface BarItem {
  key: string | number
  label: string
  value: number
  /** 오른쪽 보조 표기 (예: "62.5%") */
  note?: string
  color?: string | null
}

/**
 * 가로 막대 목록. 값은 항상 텍스트로도 보여주므로 막대는 보조 시각화다(색만으로 정보 전달하지 않음).
 * 차트 디자인은 디자인 재설정 단계(D-25)에서 다듬는다.
 */
export function BarList({ items, max, emptyText = '데이터가 없어요' }: { items: BarItem[]; max?: number; emptyText?: string }) {
  if (items.length === 0) return <p className="py-6 text-center text-sm text-ink-subtle">{emptyText}</p>
  const top = max ?? Math.max(...items.map((i) => i.value), 1)

  return (
    <ul className="space-y-3">
      {items.map((item) => (
        <li key={item.key}>
          <div className="mb-1 flex items-baseline justify-between gap-3 text-sm">
            <span className="truncate font-medium">{item.label}</span>
            <span className="shrink-0 tabular-nums">
              {item.note && <span className="mr-2 text-xs text-ink-subtle">{item.note}</span>}
              <span className="font-semibold">{formatAmount(item.value)}</span>
            </span>
          </div>
          <div className="h-2 overflow-hidden rounded-full bg-canvas" aria-hidden="true">
            <div
              className="h-full rounded-full"
              style={{ width: `${Math.max((item.value / top) * 100, item.value > 0 ? 2 : 0)}%`, backgroundColor: item.color ?? 'var(--color-accent-strong)' }}
            />
          </div>
        </li>
      ))}
    </ul>
  )
}
