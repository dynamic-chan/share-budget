import { useMutation } from '@tanstack/react-query'
import { useState, type FormEvent } from 'react'
import { Link, useSearchParams } from 'react-router'
import { authApi } from '@/api/auth'
import { toApiError } from '@/api/client'
import { applySession } from '@/api/session'
import { AuthLayout } from '@/components/layout/AuthLayout'
import { Button } from '@/components/ui/Button'
import { FormAlert } from '@/components/ui/FormAlert'
import { TextField } from '@/components/ui/TextField'
import { AGE_REQUIRED_MESSAGE, AgeCheck } from '@/features/auth/AgeCheck'
import { SocialLoginButtons } from '@/features/auth/SocialLoginButtons'
import { rememberLoginMethod } from '@/lib/lastLogin'
import { compactErrors, PASSWORD_HINT, validateEmail, validateNickname, validatePassword } from '@/lib/validation'

type Field = 'email' | 'nickname' | 'password' | 'passwordConfirm'
/** 입력칸 + 약관 동의·만 14세 확인 체크 */
type ErrorField = Field | 'agreedToTerms' | 'atLeast14'
type EmailCheck = 'idle' | 'checking' | 'available' | 'taken'

export function SignupPage() {
  const [params] = useSearchParams()
  const [form, setForm] = useState<Record<Field, string>>({ email: '', nickname: '', password: '', passwordConfirm: '' })
  const [errors, setErrors] = useState<Partial<Record<ErrorField, string>>>({})
  const [emailCheck, setEmailCheck] = useState<EmailCheck>('idle')
  const [agreed, setAgreed] = useState(false)
  const [atLeast14, setAtLeast14] = useState(false)

  // 가입하면 바로 로그인 상태가 되고 GuestOnly 가 홈(또는 redirect)으로 이동시킨다
  const signup = useMutation({
    mutationFn: authApi.signup,
    onSuccess: (session) => {
      rememberLoginMethod('email')
      applySession(session)
    },
    onError: (e) => {
      const error = toApiError(e)
      if (error.code === 'DUPLICATE_EMAIL') {
        setEmailCheck('taken')
        setErrors((prev) => ({ ...prev, email: error.message }))
      } else {
        setErrors(error.fieldErrorMap)
      }
    },
  })

  const update = (field: Field) => (value: string) => {
    setForm((f) => ({ ...f, [field]: value }))
    setErrors((e) => ({ ...e, [field]: undefined }))
    if (field === 'email') setEmailCheck('idle')
  }

  /** 입력을 마치면 이메일 중복을 미리 확인한다 (최종 판단은 가입 요청 시 서버) */
  const checkEmail = async () => {
    if (validateEmail(form.email)) return
    setEmailCheck('checking')
    try {
      const { available } = await authApi.emailAvailability(form.email.trim())
      setEmailCheck(available ? 'available' : 'taken')
      if (!available) setErrors((e) => ({ ...e, email: '이미 가입된 이메일입니다.' }))
    } catch {
      setEmailCheck('idle')
    }
  }

  const onSubmit = (event: FormEvent) => {
    event.preventDefault()
    const next = compactErrors({
      email: validateEmail(form.email) ?? (emailCheck === 'taken' ? '이미 가입된 이메일입니다.' : undefined),
      nickname: validateNickname(form.nickname),
      password: validatePassword(form.password),
      passwordConfirm: form.password !== form.passwordConfirm ? '비밀번호가 일치하지 않습니다.' : undefined,
      agreedToTerms: agreed ? undefined : '이용약관과 개인정보 수집·이용에 동의해 주세요.',
      atLeast14: atLeast14 ? undefined : AGE_REQUIRED_MESSAGE,
    })
    setErrors(next)
    if (Object.keys(next).length === 0) {
      signup.mutate({
        email: form.email.trim(),
        nickname: form.nickname.trim(),
        password: form.password,
        agreedToTerms: true,
        atLeast14: true,
      })
    }
  }

  const serverError =
    signup.isError && toApiError(signup.error).code !== 'DUPLICATE_EMAIL' && toApiError(signup.error).fieldErrors.length === 0
      ? toApiError(signup.error).message
      : null
  const loginHref = params.get('redirect') ? `/login?redirect=${encodeURIComponent(params.get('redirect')!)}` : '/login'

  return (
    <AuthLayout
      title="회원가입"
      description="가입하면 나만 보는 개인 가계부가 바로 만들어져요."
      footer={
        <>
          이미 계정이 있나요?{' '}
          <Link to={loginHref} className="font-semibold text-accent-strong underline-offset-4 hover:underline">
            로그인
          </Link>
        </>
      }
    >
      <form noValidate onSubmit={onSubmit} className="space-y-4">
        {serverError && <FormAlert>{serverError}</FormAlert>}

        <TextField
          label="이메일"
          type="email"
          inputMode="email"
          autoComplete="email"
          autoFocus
          value={form.email}
          onChange={(e) => update('email')(e.target.value)}
          onBlur={() => void checkEmail()}
          error={errors.email}
          hint={emailCheck === 'checking' ? '확인 중…' : emailCheck === 'available' ? '사용할 수 있는 이메일입니다.' : undefined}
          hintTone={emailCheck === 'available' ? 'success' : 'muted'}
        />
        <TextField
          label="닉네임"
          autoComplete="nickname"
          maxLength={30}
          value={form.nickname}
          onChange={(e) => update('nickname')(e.target.value)}
          error={errors.nickname}
          hint="공유 가계부에서 다른 구성원에게 보이는 이름이에요."
        />
        <TextField
          label="비밀번호"
          type="password"
          autoComplete="new-password"
          maxLength={64}
          value={form.password}
          onChange={(e) => update('password')(e.target.value)}
          error={errors.password}
          hint={PASSWORD_HINT}
        />
        <TextField
          label="비밀번호 확인"
          type="password"
          autoComplete="new-password"
          maxLength={64}
          value={form.passwordConfirm}
          onChange={(e) => update('passwordConfirm')(e.target.value)}
          error={errors.passwordConfirm}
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
          {errors.agreedToTerms && (
            <p id="agree-error" className="mt-1.5 text-sm text-expense">{errors.agreedToTerms}</p>
          )}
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
          {signup.isPending ? '가입하는 중…' : '가입하기'}
        </Button>
      </form>
      <SocialLoginButtons next={params.get('redirect')} mode="signup" />
    </AuthLayout>
  )
}
