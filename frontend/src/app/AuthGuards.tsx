import { useEffect } from 'react'
import { Navigate, Outlet, useLocation, useSearchParams } from 'react-router'
import { FullScreenLoader } from '@/components/ui/FullScreenLoader'
import { isInstalledApp } from '@/lib/pwa'
import { safeRedirect } from '@/lib/validation'
import { useAuthStore } from '@/stores/authStore'

/**
 * 소개 랜딩 페이지 — SPA 밖의 정적 페이지(frontend/public/landing).
 * 개발 서버와 Nginx 모두 디렉터리 주소(/landing/)를 SPA 로 넘기므로 파일 이름까지 쓴다.
 */
const LANDING_URL = '/landing/index.html'

/** SPA 밖의 랜딩 페이지로 전체 페이지 이동 (뒤로 가기에 `/` 를 남기지 않는다) */
function GoToLanding() {
  useEffect(() => {
    window.location.replace(LANDING_URL)
  }, [])
  return <FullScreenLoader />
}

/**
 * 로그인이 필요한 화면. 비로그인이면 로그인 화면으로 보내고, 로그인 후 원래 화면으로 돌아온다.
 * 단, 비로그인으로 첫 화면(`/`)에 오면 서비스 소개 랜딩 페이지를 보여준다.
 * 설치한 앱(PWA)으로 열었을 때는 이미 서비스를 아는 사람이므로 랜딩을 건너뛰고 로그인 화면으로 간다.
 */
export function RequireAuth() {
  const status = useAuthStore((s) => s.status)
  const location = useLocation()

  if (status === 'unknown') return <FullScreenLoader label="로그인 정보를 확인하고 있어요" />
  if (status === 'anonymous') {
    if (location.pathname === '/' && !location.search && !isInstalledApp()) return <GoToLanding />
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
