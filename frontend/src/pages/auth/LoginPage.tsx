import { useMutation } from '@tanstack/react-query'
import { useState, type FormEvent } from 'react'
import { Link, useLocation, useSearchParams } from 'react-router'
import { authApi } from '@/api/auth'
import { toApiError } from '@/api/client'
import { applySession } from '@/api/session'
import { AuthLayout } from '@/components/layout/AuthLayout'
import { Button } from '@/components/ui/Button'
import { FormAlert } from '@/components/ui/FormAlert'
import { Icon } from '@/components/ui/Icon'
import { TextField } from '@/components/ui/TextField'
import { RecentBadge, SocialLoginButtons } from '@/features/auth/SocialLoginButtons'
import { useInstallApp } from '@/features/pwa/useInstallApp'
import { lastLoginMethod, rememberLoginMethod } from '@/lib/lastLogin'
import { compactErrors, validateEmail } from '@/lib/validation'

type Field = 'email' | 'password'

export function LoginPage() {
  const [params] = useSearchParams()
  const notice = (useLocation().state as { notice?: string } | null)?.notice
  const [form, setForm] = useState({ email: '', password: '' })
  const [errors, setErrors] = useState<Partial<Record<Field, string>>>({})
  const [lastMethod] = useState(lastLoginMethod)

  // 성공하면 GuestOnly 가 redirect 파라미터(또는 홈)로 이동시킨다
  const login = useMutation({
    mutationFn: authApi.login,
    onSuccess: (session) => {
      rememberLoginMethod('email')
      applySession(session)
    },
    onError: (e) => setErrors(toApiError(e).fieldErrorMap),
  })

  const update = (field: Field) => (value: string) => {
    setForm((f) => ({ ...f, [field]: value }))
    setErrors((e) => ({ ...e, [field]: undefined }))
  }

  const onSubmit = (event: FormEvent) => {
    event.preventDefault()
    const next = compactErrors({
      email: validateEmail(form.email),
      password: form.password ? undefined : '비밀번호를 입력해 주세요.',
    })
    setErrors(next)
    if (Object.keys(next).length === 0) {
      login.mutate({ email: form.email.trim(), password: form.password })
    }
  }

  const serverError = login.isError && toApiError(login.error).fieldErrors.length === 0 ? toApiError(login.error).message : null
  const signupHref = params.get('redirect') ? `/signup?redirect=${encodeURIComponent(params.get('redirect')!)}` : '/signup'

  return (
    <AuthLayout
      title="로그인"
      description="개인 가계부와 함께 쓰는 가계부를 한곳에서 관리하세요."
      footer={
        <>
          아직 계정이 없나요?{' '}
          <Link to={signupHref} className="font-semibold text-accent-strong underline-offset-4 hover:underline">
            회원가입
          </Link>
        </>
      }
    >
      <form noValidate onSubmit={onSubmit} className="space-y-4">
        {notice && <FormAlert tone="info">{notice}</FormAlert>}
        {serverError && <FormAlert>{serverError}</FormAlert>}

        <TextField
          label="이메일"
          type="email"
          inputMode="email"
          autoComplete="email"
          autoFocus
          value={form.email}
          onChange={(e) => update('email')(e.target.value)}
          error={errors.email}
        />
        <TextField
          label="비밀번호"
          type="password"
          autoComplete="current-password"
          value={form.password}
          onChange={(e) => update('password')(e.target.value)}
          error={errors.password}
        />
        <div className="-mt-1 text-right">
          <Link to="/forgot-password" className="text-sm text-ink-muted underline-offset-4 hover:text-ink hover:underline">
            비밀번호를 잊으셨나요?
          </Link>
        </div>

        <div className="relative mt-2">
          <Button type="submit" size="lg" fullWidth disabled={login.isPending}>
            {login.isPending ? '로그인 중…' : '로그인'}
          </Button>
          {lastMethod === 'email' && <RecentBadge />}
        </div>
      </form>
      <SocialLoginButtons next={params.get('redirect')} lastMethod={lastMethod} />
      <InstallAppLink />
    </AuthLayout>
  )
}

/** 로그인 화면 아래 "앱으로 설치하기" (D-33). 설치할 수 없거나 이미 앱이면 보이지 않는다 */
function InstallAppLink() {
  const { mode, start, guideDialog } = useInstallApp()
  if (!mode) return null
  return (
    <div className="mt-4 text-center">
      <button
        type="button"
        onClick={start}
        className="inline-flex h-11 items-center gap-1.5 px-2 text-sm font-medium text-ink-muted underline-offset-4 hover:text-ink hover:underline"
      >
        <Icon name="download" size={16} />
        앱으로 설치하기
      </button>
      {guideDialog}
    </div>
  )
}
