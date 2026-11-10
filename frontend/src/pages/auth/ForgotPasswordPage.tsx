import { useMutation } from '@tanstack/react-query'
import { useState, type FormEvent } from 'react'
import { Link } from 'react-router'
import { authApi } from '@/api/auth'
import { toApiError } from '@/api/client'
import { AuthLayout } from '@/components/layout/AuthLayout'
import { Button } from '@/components/ui/Button'
import { FormAlert } from '@/components/ui/FormAlert'
import { TextField } from '@/components/ui/TextField'
import { validateEmail } from '@/lib/validation'

/** 비밀번호 재설정 메일 요청 (D-31). 가입 여부를 드러내지 않도록 항상 같은 안내를 보여준다 */
export function ForgotPasswordPage() {
  const [email, setEmail] = useState('')
  const [error, setError] = useState<string>()

  const send = useMutation({
    mutationFn: authApi.requestPasswordReset,
    onError: (e) => setError(toApiError(e).fieldErrorMap.email),
  })

  const onSubmit = (event: FormEvent) => {
    event.preventDefault()
    const message = validateEmail(email)
    setError(message)
    if (!message) send.mutate(email.trim())
  }

  const serverError = send.isError && !toApiError(send.error).fieldErrorMap.email ? toApiError(send.error).message : null

  return (
    <AuthLayout
      title="비밀번호 재설정"
      description="가입한 이메일로 새 비밀번호를 정하는 링크를 보내 드려요."
      footer={
        <Link to="/login" className="font-semibold text-accent-strong underline-offset-4 hover:underline">
          로그인으로 돌아가기
        </Link>
      }
    >
      {send.isSuccess ? (
        <div className="space-y-4">
          <FormAlert tone="info">
            {email.trim()} 로 가입되어 있다면 재설정 링크를 보냈어요. 30분 안에 메일의 링크를 눌러 주세요.
          </FormAlert>
          <p className="text-sm text-ink-muted">
            메일이 보이지 않으면 스팸함을 확인해 주세요. 다시 보내기는 1분 뒤에 할 수 있어요.
          </p>
          <Button variant="secondary" fullWidth onClick={() => send.reset()}>
            다른 이메일로 보내기
          </Button>
        </div>
      ) : (
        <form noValidate onSubmit={onSubmit} className="space-y-4">
          {serverError && <FormAlert>{serverError}</FormAlert>}
          <TextField
            label="이메일"
            type="email"
            inputMode="email"
            autoComplete="email"
            autoFocus
            value={email}
            onChange={(e) => {
              setEmail(e.target.value)
              setError(undefined)
            }}
            error={error}
          />
          <Button type="submit" size="lg" fullWidth disabled={send.isPending} className="mt-2">
            {send.isPending ? '보내는 중…' : '재설정 링크 받기'}
          </Button>
        </form>
      )}
    </AuthLayout>
  )
}
