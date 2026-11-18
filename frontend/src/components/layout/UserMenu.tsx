import { NavLink } from 'react-router'
import { Icon } from '@/components/ui/Icon'
import { useLogout } from '@/features/auth/useLogout'
import { cn } from '@/lib/cn'
import { useAuthStore } from '@/stores/authStore'

/** PC 사이드바 하단: 사용자 정보 + 설정 + 로그아웃 */
export function UserMenu() {
  const user = useAuthStore((s) => s.user)
  const logout = useLogout()
  if (!user) return null

  return (
    <div className="flex items-center gap-2">
      <NavLink
        to="/settings"
        className={({ isActive }) =>
          cn(
            'flex min-w-0 flex-1 items-center gap-3 rounded-xl px-2 py-2 transition-colors',
            isActive ? 'bg-accent-soft' : 'hover:bg-canvas',
          )
        }
      >
        <span className="grid size-9 shrink-0 place-items-center rounded-full bg-accent-soft text-sm font-bold text-accent-strong">
          {user.nickname.slice(0, 1)}
        </span>
        <span className="min-w-0">
          <span className="block truncate text-sm font-semibold text-ink">{user.nickname}</span>
          <span className="block truncate text-xs text-ink-subtle">{user.email ?? '간편 로그인 계정'}</span>
        </span>
      </NavLink>
      <button
        type="button"
        onClick={() => logout.mutate()}
        disabled={logout.isPending}
        aria-label="로그아웃"
        title="로그아웃"
        className="grid size-10 shrink-0 place-items-center rounded-xl text-ink-muted hover:bg-canvas hover:text-ink"
      >
        <Icon name="logout" size={20} />
      </button>
    </div>
  )
}
