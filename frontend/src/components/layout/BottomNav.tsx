import { NavLink } from 'react-router'
import { Icon } from '@/components/ui/Icon'
import { cn } from '@/lib/cn'
import { useNavItems, type NavItem } from './navigation'

function TabLink({ item }: { item: NavItem }) {
  return (
    <NavLink
      to={item.to}
      end={item.end}
      className={({ isActive }) =>
        cn(
          'flex h-full flex-1 flex-col items-center justify-center gap-0.5 text-[11px] font-medium',
          isActive ? 'text-accent-strong' : 'text-ink-subtle',
        )
      }
    >
      <Icon name={item.icon} size={22} />
      {item.label}
    </NavLink>
  )
}

/** 모바일 하단 탭. 가장 자주 쓰는 "거래 등록"을 엄지가 닿는 중앙에 배치한다. */
export function BottomNav() {
  const { bottom } = useNavItems()

  return (
    <nav
      aria-label="하단 메뉴"
      className="fixed inset-x-0 bottom-0 z-30 border-t border-line bg-surface/95 pb-[env(safe-area-inset-bottom)] backdrop-blur lg:hidden"
    >
      <div className="mx-auto flex h-16 max-w-lg items-center">
        {bottom.left.map((item) => (
          <TabLink key={item.key} item={item} />
        ))}
        <div className="flex flex-1 justify-center">
          <NavLink
            to={bottom.center.to}
            aria-label={bottom.center.label}
            className="-mt-6 grid size-14 place-items-center rounded-full bg-accent text-on-accent shadow-lg shadow-accent/40 transition-transform active:scale-95"
          >
            <Icon name="plus" size={26} strokeWidth={2.2} />
          </NavLink>
        </div>
        {bottom.right.map((item) => (
          <TabLink key={item.key} item={item} />
        ))}
      </div>
    </nav>
  )
}
