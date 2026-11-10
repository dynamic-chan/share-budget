import type { ReactNode } from 'react'
import { Link } from 'react-router'

/** 로그인·회원가입·초대 등 사이드바 없는 단독 화면 */
export function AuthLayout({ title, description, children, footer }: {
  title: string
  description?: string
  children: ReactNode
  footer?: ReactNode
}) {
  return (
    <div className="flex min-h-dvh flex-col items-center px-4 pt-[max(3rem,env(safe-area-inset-top))] pb-10 sm:justify-center sm:pt-10">
      <Link to="/" className="mb-8 flex items-center gap-2" aria-label="Shared Ledger 홈">
        <img src="/favicon.svg" alt="" className="size-8" />
        <span className="text-lg font-bold tracking-tight">Shared Ledger</span>
      </Link>

      <main className="w-full max-w-sm">
        <div className="rounded-card bg-surface p-6 shadow-card ring-1 ring-line sm:p-7">
          <h1 className="text-xl font-bold tracking-tight">{title}</h1>
          {description && <p className="mt-1.5 text-sm text-ink-muted">{description}</p>}
          <div className="mt-6">{children}</div>
        </div>
        {footer && <div className="mt-5 text-center text-sm text-ink-muted">{footer}</div>}
      </main>
    </div>
  )
}
