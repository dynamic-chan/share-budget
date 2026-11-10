import type { ReactNode } from 'react'
import { cn } from '@/lib/cn'
import { Icon } from './Icon'

/** 폼 상단의 서버 오류·안내 메시지 */
export function FormAlert({ tone = 'error', children }: { tone?: 'error' | 'info'; children: ReactNode }) {
  return (
    <div
      role={tone === 'error' ? 'alert' : 'status'}
      className={cn(
        'flex items-start gap-2.5 rounded-xl px-4 py-3 text-sm',
        tone === 'error' ? 'bg-expense-soft text-expense' : 'bg-accent-soft text-accent-strong',
      )}
    >
      <Icon name="alert" size={18} className="mt-px shrink-0" />
      <div className="min-w-0">{children}</div>
    </div>
  )
}
