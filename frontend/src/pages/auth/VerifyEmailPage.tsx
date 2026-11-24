import { useEffect, useRef, useState } from 'react'
import { Link } from 'react-router'
import { authApi } from '@/api/auth'
import { toApiError } from '@/api/client'
import { refreshSession } from '@/api/session'
import { AuthLayout } from '@/components/layout/AuthLayout'
import { ButtonLink } from '@/components/ui/Button'
import { FormAlert } from '@/components/ui/FormAlert'
import { FullScreenLoader } from '@/components/ui/FullScreenLoader'
import { useAuthStore } from '@/stores/authStore'
import { clearHashFromUrl, readTokenFromHash } from '@/lib/urlToken'

type Result = { state: 'pending' } | { state: 'done' } | { state: 'failed'; message: string }

/**
 * 인증 메일 링크(#token=...)로 여는 화면 (D-50). 로그인 여부와 관계없이 열린다.
 * 열자마자 인증하고, 이 브라우저에 로그인이 남아 있으면 인증된 토큰으로 바꿔 받는다.
 */
export function VerifyEmailPage() {
  const [token] = useState(readTokenFromHash)
  const [result, setResult] = useState<Result>(() =>
    token ? { state: 'pending' } : { state: 'failed', message: '인증 링크가 올바르지 않습니다. 메일의 링크를 다시 눌러 주세요.' },
  )
  const started = useRef(false)
  const loggedIn = useAuthStore((s) => s.status === 'authenticated')

  useEffect(clearHashFromUrl, [])

  useEffect(() => {
    if (!token || started.current) return
    started.current = true
    authApi
      .confirmEmailVerification(token)
      .then(async () => {
        await refreshSession()
        setResult({ state: 'done' })
      })
      .catch(async (e: unknown) => {
        // 이미 인증을 마친 링크를 다시 연 경우: 로그인돼 있고 인증됐으면 성공으로 보여 준다
        if ((await refreshSession()) && useAuthStore.getState().user?.emailVerified) {
          setResult({ state: 'done' })
          return
        }
        setResult({ state: 'failed', message: toApiError(e).message })
      })
  }, [token])

  if (result.state === 'pending') return <FullScreenLoader label="이메일을 인증하고 있어요" />

  if (result.state === 'done') {
    return (
      <AuthLayout title="이메일 인증을 마쳤어요" description="이제 같이가의 모든 기능을 쓸 수 있어요.">
        <ButtonLink to={loggedIn ? '/' : '/login'} size="lg" fullWidth>
          {loggedIn ? '가계부 열기' : '로그인하기'}
        </ButtonLink>
      </AuthLayout>
    )
  }

  return (
    <AuthLayout
      title="인증하지 못했어요"
      footer={
        <Link to="/" className="font-semibold text-accent-strong underline-offset-4 hover:underline">
          처음 화면으로
        </Link>
      }
    >
      <div className="space-y-4">
        <FormAlert>{result.message}</FormAlert>
        <p className="text-sm text-ink-muted">로그인하면 인증 메일을 다시 받을 수 있어요.</p>
        <ButtonLink to={loggedIn ? '/' : '/login'} variant="secondary" size="lg" fullWidth>
          {loggedIn ? '인증 메일 다시 받기' : '로그인하기'}
        </ButtonLink>
      </div>
    </AuthLayout>
  )
}
