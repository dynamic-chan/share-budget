import { useMutation, useQuery } from '@tanstack/react-query'
import { useState, type FormEvent } from 'react'
import { authApi, type OAuthSignupInfo } from '@/api/auth'
import { toApiError } from '@/api/client'
import { applySession } from '@/api/session'
import { AuthLayout } from '@/components/layout/AuthLayout'
import { Button, ButtonLink } from '@/components/ui/Button'
import { FormAlert } from '@/components/ui/FormAlert'
import { ErrorState, LoadingState } from '@/components/ui/StateViews'
import { TextField } from '@/components/ui/TextField'
import { AGE_REQUIRED_MESSAGE, AgeCheck } from '@/features/auth/AgeCheck'
import { ProviderLogo } from '@/features/auth/SocialLoginButtons'
import { rememberLoginMethod } from '@/lib/lastLogin'
import { validateNickname } from '@/lib/validation'

/**
 * 간편 로그인으로 처음 온 사람의 가입 (D-37·D-38): 닉네임 + 약관 동의 한 화면.
 * 제공자 정보는 서버가 심은 가입 티켓 쿠키(10분)에 있다. 가입하면 바로 로그인되고 GuestOnly 가 redirect 로 보낸다.
 */
export function OAuthSignupPage() {
  const info = useQuery({ queryKey: ['oauth-signup'], queryFn: authApi.oauthSignupInfo, retry: false, staleTime: Infinity })

  if (info.isPending) {
    return (
      <AuthLayout title="간편 가입">
        <LoadingState lines={3} />
      </AuthLayout>
    )
  }
  if (info.isError) {
    const error = toApiError(info.error)
    return (
      <AuthLayout title="간편 가입">
        {error.code === 'OAUTH_SIGNUP_EXPIRED' ? (
          <>
            <FormAlert>{error.message}</FormAlert>
            <ButtonLink to="/login" size="lg" fullWidth className="mt-5">로그인 화면으로</ButtonLink>
          </>
        ) : (
          <ErrorState message={error.message} onRetry={() => void info.refetch()} />
        )}
      </AuthLayout>
    )
  }
  return <SignupForm info={info.data} />
}

function SignupForm({ info }: { info: OAuthSignupInfo }) {
  const [nickname, setNickname] = useState(info.nickname ?? '')
  const [agreed, setAgreed] = useState(false)
  const [atLeast14, setAtLeast14] = useState(false)
  const [errors, setErrors] = useState<{ nickname?: string; agreedToTerms?: string; atLeast14?: string }>({})

  const signup = useMutation({
    mutationFn: authApi.oauthSignup,
    onSuccess: (session) => {
      rememberLoginMethod(info.provider)
      applySession(session)
    },
    onError: (e) => setErrors(toApiError(e).fieldErrorMap),
  })

  const onSubmit = (event: FormEvent) => {
    event.preventDefault()
    const next = {
      nickname: validateNickname(nickname),
      agreedToTerms: agreed ? undefined : '이용약관과 개인정보 수집·이용에 동의해 주세요.',
      atLeast14: atLeast14 ? undefined : AGE_REQUIRED_MESSAGE,
    }
    setErrors(next)
    if (!next.nickname && !next.agreedToTerms && !next.atLeast14) {
      signup.mutate({ nickname: nickname.trim(), agreedToTerms: true, atLeast14: true })
    }
  }

  const serverError = signup.isError && toApiError(signup.error).fieldErrors.length === 0 ? toApiError(signup.error).message : null

  return (
    <AuthLayout title="거의 다 됐어요" description="가입하면 나만 보는 개인 가계부가 바로 만들어져요.">
      <form noValidate onSubmit={onSubmit} className="space-y-4">
        {serverError && <FormAlert>{serverError}</FormAlert>}

        <div className="flex items-center gap-3 rounded-xl bg-canvas px-4 py-3">
          <span className={info.provider === 'kakao' ? 'grid size-8 shrink-0 place-items-center rounded-full bg-kakao text-on-kakao' : 'grid size-8 shrink-0 place-items-center rounded-full bg-surface ring-1 ring-line'}>
            <ProviderLogo provider={info.provider} size={16} />
          </span>
          <div className="min-w-0 text-sm">
            <p className="font-semibold">{info.label} 계정으로 가입</p>
            <p className="truncate text-ink-muted">{info.email ?? '이메일 없이 가입해요'}</p>
          </div>
        </div>
        {!info.email && (
          <p className="text-sm text-ink-muted">
            이메일이 없으면 이메일로 초대받기와 비밀번호 찾기를 쓸 수 없어요. 초대 링크·코드로는 참여할 수 있어요.
          </p>
        )}

        <TextField
          label="닉네임"
          autoComplete="nickname"
          maxLength={30}
          autoFocus
          value={nickname}
          onChange={(e) => {
            setNickname(e.target.value)
            setErrors((prev) => ({ ...prev, nickname: undefined }))
          }}
          error={errors.nickname}
          hint="공유 가계부에서 다른 구성원에게 보이는 이름이에요."
        />

        <div>
          <label className="flex cursor-pointer items-start gap-2.5 text-sm leading-relaxed">
            <input
              type="checkbox"
              checked={agreed}
              onChange={(e) => {
                setAgreed(e.target.checked)
                setErrors((prev) => ({ ...prev, agreedToTerms: undefined }))
              }}
              aria-invalid={errors.agreedToTerms ? true : undefined}
              aria-describedby={errors.agreedToTerms ? 'agree-error' : undefined}
              className="mt-0.5 size-4 shrink-0 accent-accent-strong"
            />
            <span>
              <a href="/terms" target="_blank" rel="noopener" className="font-medium text-accent-strong underline underline-offset-4">이용약관</a>
              과{' '}
              <a href="/privacy" target="_blank" rel="noopener" className="font-medium text-accent-strong underline underline-offset-4">개인정보 수집·이용</a>
              에 동의합니다 (필수)
            </span>
          </label>
          {errors.agreedToTerms && <p id="agree-error" className="mt-1.5 text-sm text-expense">{errors.agreedToTerms}</p>}
        </div>
        <AgeCheck
          checked={atLeast14}
          error={errors.atLeast14}
          onChange={(checked) => {
            setAtLeast14(checked)
            setErrors((prev) => ({ ...prev, atLeast14: undefined }))
          }}
        />

        <Button type="submit" size="lg" fullWidth disabled={signup.isPending} className="mt-2">
          {signup.isPending ? '가입하는 중…' : '가입하고 시작하기'}
        </Button>
      </form>
    </AuthLayout>
  )
}
