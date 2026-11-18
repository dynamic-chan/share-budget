import { Link } from 'react-router'
import { PageHeader } from '@/components/layout/PageHeader'
import { useNavItems } from '@/components/layout/navigation'
import { Icon } from '@/components/ui/Icon'
import { useLogout } from '@/features/auth/useLogout'
import { useAuthStore } from '@/stores/authStore'

/** 모바일 "더보기" — 하단 탭에 없는 메뉴 모음 */
export function MorePage() {
  const { more } = useNavItems()
  const user = useAuthStore((s) => s.user)
  const logout = useLogout()

  return (
    <>
      <PageHeader title="더보기" description={user ? (user.email ? `${user.nickname} · ${user.email}` : user.nickname) : undefined} />
      <ul className="divide-y divide-line overflow-hidden rounded-card bg-surface ring-1 ring-line">
        {more.map((item) => (
          <li key={item.key}>
            <Link to={item.to} className="flex h-14 items-center gap-3 px-4 text-[15px] font-medium active:bg-canvas">
              <Icon name={item.icon} className="text-ink-muted" />
              {item.label}
            </Link>
          </li>
        ))}
        <li>
          <button
            type="button"
            onClick={() => logout.mutate()}
            disabled={logout.isPending}
            className="flex h-14 w-full items-center gap-3 px-4 text-left text-[15px] font-medium text-ink-muted active:bg-canvas"
          >
            <Icon name="logout" />
            로그아웃
          </button>
        </li>
      </ul>
    </>
  )
}
