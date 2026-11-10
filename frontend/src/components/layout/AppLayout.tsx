import { Outlet } from 'react-router'
import { BookSwitcher } from './BookSwitcher'
import { BottomNav } from './BottomNav'
import { Sidebar } from './Sidebar'

/**
 * 로그인 후 공통 레이아웃
 * - PC(lg≥1024px): 좌측 사이드바
 * - 모바일: 상단 가계부 스위처 + 하단 탭
 */
export function AppLayout() {
  return (
    <div className="min-h-dvh lg:flex">
      <Sidebar />

      <div className="flex min-w-0 flex-1 flex-col">
        <header className="sticky top-0 z-20 flex h-14 items-center border-b border-line bg-canvas/90 px-4 pt-[env(safe-area-inset-top)] backdrop-blur lg:hidden">
          <BookSwitcher compact />
        </header>

        <main className="mx-auto w-full max-w-5xl flex-1 px-4 pt-5 pb-28 lg:px-8 lg:py-8">
          <Outlet />
        </main>
      </div>

      <BottomNav />
    </div>
  )
}
