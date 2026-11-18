import { useEffect } from 'react'
import { Navigate, useSearchParams } from 'react-router'
import { AuthLayout } from '@/components/layout/AuthLayout'
import { ButtonLink } from '@/components/ui/Button'
import { FormAlert } from '@/components/ui/FormAlert'
import { FullScreenLoader } from '@/components/ui/FullScreenLoader'
import { OAUTH_ERROR_MESSAGES } from '@/features/auth/oauth'
import { rememberLoginMethod } from '@/lib/lastLogin'
import { safeRedirect } from '@/lib/validation'
import { useAuthStore } from '@/stores/authStore'

/**
 * 간편 로그인이 끝나고 서버가 돌려보내는 화면 (/oauth/result?status=...&next=...).
 * - success: 서버가 Refresh 쿠키를 심었으므로 앱 시작 시 세션 복구(restoreSession)가 로그인 상태를 만든다 → next 로 이동
 * - signup: 처음 온 사람 → 닉네임·약관 동의 화면
 * - linked: 설정 > 로그인 수단에서 연결 완료
 * - error: 안내 문구 + 돌아갈 버튼
 */
export function OAuthResultPage() {
  const [params] = useSearchParams()
  const status = params.get('status')
  const next = safeRedirect(params.get('next'))
  const code = params.get('code') ?? ''
  const authStatus = useAuthStore((s) => s.status)
  const provider = params.get('provider')

  useEffect(() => {
    if (status === 'success' && authStatus === 'authenticated') rememberLoginMethod(provider)
  }, [status, authStatus, provider])

  if (status === 'signup') {
    return <Navigate to={`/oauth/signup?redirect=${encodeURIComponent(next)}`} replace />
  }
  if (status === 'success' || status === 'linked') {
    if (authStatus === 'unknown') return <FullScreenLoader label="로그인 정보를 확인하고 있어요" />
    if (authStatus === 'authenticated') {
      const notice = status === 'linked' ? '로그인 수단을 연결했어요.' : undefined
      return <Navigate to={next} replace state={notice ? { notice } : undefined} />
    }
  }

  // 오류, 또는 성공이라는데 세션을 만들지 못한 경우(쿠키 차단 등)
  const message = OAUTH_ERROR_MESSAGES[code] ?? '로그인을 마치지 못했어요. 다시 시도해 주세요.'
  const signedIn = authStatus === 'authenticated'
  const loginHref = next === '/' ? '/login' : `/login?redirect=${encodeURIComponent(next)}`

  return (
    <AuthLayout title={code === 'OAUTH_CANCELLED' ? '로그인 취소' : '간편 로그인을 마치지 못했어요'}>
      <FormAlert tone={code === 'OAUTH_CANCELLED' ? 'info' : 'error'}>{message}</FormAlert>
      <ButtonLink to={signedIn ? '/settings' : loginHref} size="lg" fullWidth className="mt-5">
        {signedIn ? '설정으로 돌아가기' : code === 'OAUTH_EMAIL_IN_USE' ? '이메일로 로그인하기' : '로그인 화면으로'}
      </ButtonLink>
    </AuthLayout>
  )
}
