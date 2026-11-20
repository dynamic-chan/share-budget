import { NavLink } from 'react-router'
import { Icon } from '@/components/ui/Icon'
import { cn } from '@/lib/cn'
import { BookSwitcher } from './BookSwitcher'
import { useNavItems, type NavItem } from './navigation'
import { UserMenu } from './UserMenu'

function SidebarLink({ item }: { item: NavItem }) {
  return (
    <NavLink
      to={item.to}
      end={item.end}
      className={({ isActive }) =>
        cn(
          'flex h-11 items-center gap-3 rounded-xl px-3 text-sm font-medium transition-colors',
          isActive ? 'bg-accent-soft text-accent-strong' : 'text-ink-muted hover:bg-canvas hover:text-ink',
        )
      }
    >
      <Icon name={item.icon} size={20} />
      {item.label}
    </NavLink>
  )
}

/** PC(lg 이상) 좌측 사이드바 */
export function Sidebar() {
  const nav = useNavItems()

  return (
    <aside className="sticky top-0 hidden h-dvh w-64 shrink-0 flex-col overflow-y-auto border-r border-line bg-surface px-4 py-6 lg:flex">
      <div className="mb-6 flex items-center gap-2 px-2">
        <img src="/favicon.svg" alt="" className="size-7" />
        <span className="text-[17px] font-bold tracking-tight">같이가</span>
      </div>

      <BookSwitcher />

      <NavLink
        to={nav.bottom.center.to}
        className="mt-4 flex h-11 items-center justify-center gap-2 rounded-xl bg-accent text-sm font-semibold text-on-accent transition-colors hover:bg-accent-hover active:scale-[0.98]"
      >
        <Icon name="plus" size={18} strokeWidth={2.2} />
        거래 등록
      </NavLink>

      <nav aria-label="주요 메뉴" className="mt-6 flex flex-1 flex-col gap-1">
        {nav.sidebar.map((item) => (
          <SidebarLink key={item.key} item={item} />
        ))}
      </nav>

      <div className="border-t border-line pt-4">
        <UserMenu />
      </div>
    </aside>
  )
}
