import type { ReactNode } from 'react'
import { Link } from 'react-router'
import { formatAmount } from '@/lib/format'

export interface BarItem {
  key: string | number
  label: string
  value: number
  /** 오른쪽 보조 표기 (예: "62.5%") */
  note?: string
  color?: string | null
  /** 펼쳐 볼 세부 내역 (막대 기준은 이 항목 값) */
  children?: BarItem[]
  /** 누르면 이동할 곳 (예: 그 카테고리의 거래 목록) */
  to?: string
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
          <Row to={item.to}>
            <div className="mb-1 flex items-baseline justify-between gap-3 text-sm">
              <span className="truncate font-medium">{item.label}</span>
              <span className="shrink-0 tabular-nums">
                {item.note && <span className="mr-2 text-xs text-ink-subtle">{item.note}</span>}
                <span className="font-semibold">{formatAmount(item.value)}</span>
                {item.to && <span className="ml-1.5 text-ink-subtle" aria-hidden="true">›</span>}
              </span>
            </div>
            <div className="h-2 overflow-hidden rounded-full bg-canvas" aria-hidden="true">
              <div
                className="h-full rounded-full"
                style={{ width: `${Math.max((item.value / top) * 100, item.value > 0 ? 2 : 0)}%`, backgroundColor: item.color ?? 'var(--color-accent-strong)' }}
              />
            </div>
          </Row>
          {item.children && item.children.length > 0 && (
            <details className="group mt-2">
              <summary className="inline-flex h-8 cursor-pointer list-none items-center gap-1 rounded-lg px-1 text-xs font-medium text-ink-muted hover:text-ink [&::-webkit-details-marker]:hidden">
                <span className="transition-transform group-open:rotate-90" aria-hidden="true">›</span>
                세부 항목 {item.children.length}개
              </summary>
              <div className="mt-2 ml-3 border-l border-line pl-3">
                <BarList items={item.children} max={item.value} />
              </div>
            </details>
          )}
        </li>
      ))}
    </ul>
  )
}

/** 이동할 곳이 있으면 줄 전체를 링크로 (터치 영역을 넓게) */
function Row({ to, children }: { to?: string; children: ReactNode }) {
  if (!to) return <div>{children}</div>
  return (
    <Link to={to} className="-mx-2 block rounded-lg px-2 py-1.5 transition-colors hover:bg-accent-soft focus-visible:outline-2 focus-visible:outline-accent-strong">
      {children}
    </Link>
  )
}
