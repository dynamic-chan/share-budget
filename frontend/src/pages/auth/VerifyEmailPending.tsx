import { useMutation } from '@tanstack/react-query'
import { useCallback, useEffect, useState } from 'react'
import { authApi } from '@/api/auth'
import { toApiError } from '@/api/client'
import { refreshSession } from '@/api/session'
import { usersApi, type UserResponse } from '@/api/users'
import { AuthLayout } from '@/components/layout/AuthLayout'
import { Button } from '@/components/ui/Button'
import { FormAlert } from '@/components/ui/FormAlert'
import { useLogout } from '@/features/auth/useLogout'
import { formatDateTime } from '@/lib/format'

const RESEND_COOLDOWN_SECONDS = 60

/**
 * 이메일 인증 전 계정의 화면 (D-50). 로그인은 됐지만 인증을 마칠 때까지 이 화면만 보여 준다.
 * 다른 탭·기기에서 메일 링크를 눌렀을 수 있으니 이 탭으로 돌아오면 인증 여부를 다시 확인한다.
 */
export function VerifyEmailPending({ user }: { user: UserResponse }) {
  const logout = useLogout()
  const [cooldown, setCooldown] = useState(0)
  const [notice, setNotice] = useState<string | null>(null)

  useEffect(() => {
    if (cooldown <= 0) return
    const timer = setTimeout(() => setCooldown((c) => c - 1), 1000)
    return () => clearTimeout(timer)
  }, [cooldown])

  const resend = useMutation({
    mutationFn: authApi.resendEmailVerification,
    onSuccess: () => {
      setCooldown(RESEND_COOLDOWN_SECONDS)
      setNotice('인증 메일을 다시 보냈어요. 메일함을 확인해 주세요.')
    },
    onError: () => setNotice(null),
  })

  /** 인증했으면 인증된 토큰으로 바꿔 받는다 → 사용자 정보가 바뀌면서 원래 화면이 열린다 */
  const check = useMutation({
    mutationFn: async () => {
      const me = await usersApi.me()
      if (me.emailVerified) await refreshSession()
      return me.emailVerified
    },
    onSuccess: (verified) => {
      if (!verified) setNotice('아직 인증 전이에요. 메일의 인증 링크를 눌러 주세요.')
    },
  })
  const { mutate: checkSilently } = useMutation({
    mutationFn: async () => {
      if ((await usersApi.me()).emailVerified) await refreshSession()
    },
  })

  const onVisible = useCallback(() => {
    if (document.visibilityState === 'visible') checkSilently()
  }, [checkSilently])
  useEffect(() => {
    document.addEventListener('visibilitychange', onVisible)
    return () => document.removeEventListener('visibilitychange', onVisible)
  }, [onVisible])

  const error = resend.isError ? toApiError(resend.error).message : check.isError ? toApiError(check.error).message : null

  return (
    <AuthLayout
      title="이메일을 인증해 주세요"
      description="가입한 이메일로 인증 링크를 보냈어요. 링크를 누르면 바로 가계부를 쓸 수 있어요."
      footer={
        <button
          type="button"
          onClick={() => logout.mutate()}
          disabled={logout.isPending}
          className="font-semibold text-accent-strong underline-offset-4 hover:underline"
        >
          로그아웃
        </button>
      }
    >
      <div className="space-y-4">
        <p className="rounded-xl bg-canvas px-4 py-3 text-sm">
          <span className="block text-xs text-ink-muted">받는 주소</span>
          <span className="break-all font-semibold">{user.email}</span>
        </p>
        {user.emailVerificationDeadline && (
          <FormAlert tone="info">
            {formatDateTime(user.emailVerificationDeadline)}까지 인증하지 않으면 가입이 취소되고 계정이 삭제돼요.
          </FormAlert>
        )}
        {notice && <FormAlert tone="info">{notice}</FormAlert>}
        {error && <FormAlert>{error}</FormAlert>}
        <Button size="lg" fullWidth disabled={check.isPending} onClick={() => check.mutate()}>
          {check.isPending ? '확인하는 중…' : '인증했어요'}
        </Button>
        <Button
          variant="secondary"
          size="lg"
          fullWidth
          disabled={resend.isPending || cooldown > 0}
          onClick={() => resend.mutate()}
        >
          {resend.isPending ? '보내는 중…' : cooldown > 0 ? `다시 보내기 (${cooldown}초)` : '인증 메일 다시 보내기'}
        </Button>
        <ul className="space-y-1 text-xs leading-relaxed text-ink-muted">
          <li>· 메일이 보이지 않으면 스팸함·프로모션함도 확인해 주세요.</li>
          <li>· 링크는 24시간 동안 한 번만 쓸 수 있어요.</li>
          <li>· 이메일을 잘못 적었다면 로그아웃한 뒤 맞는 이메일로 다시 가입해 주세요.</li>
        </ul>
      </div>
    </AuthLayout>
  )
}
