import type { HTMLAttributes, ReactNode } from 'react'
import { cn } from '@/lib/cn'

interface CardProps extends Omit<HTMLAttributes<HTMLElement>, 'title'> {
  title?: ReactNode
  action?: ReactNode
}

export function Card({ title, action, className, children, ...rest }: CardProps) {
  return (
    <section className={cn('rounded-card bg-surface p-5 shadow-card ring-1 ring-line', className)} {...rest}>
      {(title || action) && (
        // 좁은 화면에서 제목과 버튼이 한 줄에 안 들어가면 버튼을 다음 줄로 (버튼 글자는 줄바꿈 안 함)
        <header className="mb-4 flex flex-wrap items-center justify-between gap-x-3 gap-y-2">
          {title && <h2 className="min-w-0 text-[15px] font-semibold text-ink">{title}</h2>}
          {action}
        </header>
      )}
      {children}
    </section>
  )
}
