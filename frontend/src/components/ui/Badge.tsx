import type { ReactNode } from 'react'
import { cn } from '@/lib/cn'

type Tone = 'brand' | 'muted' | 'personal' | 'danger'

const tones: Record<Tone, string> = {
  brand: 'bg-accent-soft text-accent-strong',
  muted: 'bg-canvas text-ink-muted ring-1 ring-line',
  personal: 'bg-personal-soft text-personal',
  danger: 'bg-expense-soft text-expense',
}

export function Badge({ tone = 'muted', children, className }: { tone?: Tone; children: ReactNode; className?: string }) {
  return (
    <span className={cn('inline-flex h-6 shrink-0 items-center whitespace-nowrap rounded-md px-2 text-xs font-semibold', tones[tone], className)}>
      {children}
    </span>
  )
}
