import { Navigate, Outlet, useLocation, useSearchParams } from 'react-router'
import { FullScreenLoader } from '@/components/ui/FullScreenLoader'
import { safeRedirect } from '@/lib/validation'
import { useAuthStore } from '@/stores/authStore'

/** 로그인이 필요한 화면. 비로그인이면 로그인 화면으로 보내고, 로그인 후 원래 화면으로 돌아온다. */
export function RequireAuth() {
  const status = useAuthStore((s) => s.status)
  const location = useLocation()

  if (status === 'unknown') return <FullScreenLoader label="로그인 정보를 확인하고 있어요" />
  if (status === 'anonymous') {
    const redirect = encodeURIComponent(location.pathname + location.search)
    return <Navigate to={`/login?redirect=${redirect}`} replace />
  }
  return <Outlet />
}

/** 로그인·회원가입 화면. 이미 로그인했으면 원래 가려던 곳(또는 홈)으로 보낸다. */
export function GuestOnly() {
  const status = useAuthStore((s) => s.status)
  const [params] = useSearchParams()

  if (status === 'unknown') return <FullScreenLoader />
  if (status === 'authenticated') return <Navigate to={safeRedirect(params.get('redirect'))} replace />
  return <Outlet />
}
