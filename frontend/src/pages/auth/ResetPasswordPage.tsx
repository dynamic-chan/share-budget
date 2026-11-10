import { useMutation } from '@tanstack/react-query'
import { useEffect, useState, type FormEvent } from 'react'
import { Link, useNavigate } from 'react-router'
import { authApi } from '@/api/auth'
import { toApiError } from '@/api/client'
import { clearSession } from '@/api/session'
import { AuthLayout } from '@/components/layout/AuthLayout'
import { Button } from '@/components/ui/Button'
import { FormAlert } from '@/components/ui/FormAlert'
import { TextField } from '@/components/ui/TextField'
import { compactErrors, PASSWORD_HINT, validatePassword } from '@/lib/validation'

type Field = 'newPassword' | 'confirm'

/** 메일 링크(#token=...)의 토큰을 읽는다. `#` 뒤 값은 서버 로그·외부 요청의 Referer 에 실리지 않는다 */
function readTokenFromHash(): string | null {
  return new URLSearchParams(window.location.hash.slice(1)).get('token')
}

/** 새 비밀번호 정하기 (D-31). 로그인 여부와 관계없이 열린다 */
export function ResetPasswordPage() {
  const navigate = useNavigate()
  const [token] = useState(readTokenFromHash)
  const [form, setForm] = useState<Record<Field, string>>({ newPassword: '', confirm: '' })
  const [errors, setErrors] = useState<Partial<Record<Field, string>>>({})

  // 토큰을 읽은 뒤 주소창·방문 기록에서 지운다
  useEffect(() => {
    if (window.location.hash) {
      window.history.replaceState(window.history.state, '', window.location.pathname + window.location.search)
    }
  }, [])

  const reset = useMutation({
    mutationFn: authApi.confirmPasswordReset,
    onSuccess: () => {
      // 서버에서 모든 기기의 로그인이 끊겼다 — 이 브라우저의 상태도 비운다
      clearSession()
      navigate('/login', { replace: true, state: { notice: '비밀번호를 바꿨어요. 새 비밀번호로 로그인해 주세요.' } })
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
      newPassword: validatePassword(form.newPassword),
      confirm: form.newPassword !== form.confirm ? '비밀번호가 일치하지 않습니다.' : undefined,
    })
    setErrors(next)
    if (Object.keys(next).length === 0 && token) {
      reset.mutate({ token, newPassword: form.newPassword })
    }
  }

  const error = reset.isError ? toApiError(reset.error) : null
  const linkInvalid = !token || error?.code === 'PASSWORD_RESET_TOKEN_INVALID'
  const serverError = error && error.code !== 'PASSWORD_RESET_TOKEN_INVALID' && error.fieldErrors.length === 0 ? error.message : null

  return (
    <AuthLayout
      title="새 비밀번호 정하기"
      description="바꾸고 나면 로그인한 모든 기기에서 로그아웃돼요."
      footer={
        <Link to="/login" className="font-semibold text-accent-strong underline-offset-4 hover:underline">
          로그인으로 돌아가기
        </Link>
      }
    >
      {linkInvalid ? (
        <div className="space-y-4">
          <FormAlert>
            {error?.message ?? '재설정 링크가 올바르지 않습니다. 메일의 링크를 다시 눌러 주세요.'}
          </FormAlert>
          <Link
            to="/forgot-password"
            className="block text-center text-sm font-semibold text-accent-strong underline-offset-4 hover:underline"
          >
            재설정 링크 다시 받기
          </Link>
        </div>
      ) : (
        <form noValidate onSubmit={onSubmit} className="space-y-4">
          {serverError && <FormAlert>{serverError}</FormAlert>}
          <TextField
            label="새 비밀번호"
            type="password"
            autoComplete="new-password"
            autoFocus
            maxLength={64}
            value={form.newPassword}
            onChange={(e) => update('newPassword')(e.target.value)}
            error={errors.newPassword}
            hint={PASSWORD_HINT}
          />
          <TextField
            label="새 비밀번호 확인"
            type="password"
            autoComplete="new-password"
            maxLength={64}
            value={form.confirm}
            onChange={(e) => update('confirm')(e.target.value)}
            error={errors.confirm}
          />
          <Button type="submit" size="lg" fullWidth disabled={reset.isPending} className="mt-2">
            {reset.isPending ? '바꾸는 중…' : '비밀번호 바꾸기'}
          </Button>
        </form>
      )}
    </AuthLayout>
  )
}
