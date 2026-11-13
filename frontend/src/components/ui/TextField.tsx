import { useId, type InputHTMLAttributes, type ReactNode, type Ref } from 'react'
import { cn } from '@/lib/cn'

interface TextFieldProps extends Omit<InputHTMLAttributes<HTMLInputElement>, 'id'> {
  label: string
  /** 검증 오류 — 입력칸 바로 아래에 표시하고 스크린리더에 연결한다 */
  error?: string
  /** 도움말 또는 성공 안내 (오류가 있으면 오류가 우선) */
  hint?: ReactNode
  hintTone?: 'muted' | 'success'
  ref?: Ref<HTMLInputElement>
}

export function TextField({ label, error, hint, hintTone = 'muted', className, ref, ...rest }: TextFieldProps) {
  const id = useId()
  const messageId = `${id}-message`
  const message = error ?? hint

  return (
    <div className={className}>
      <label htmlFor={id} className="mb-1.5 block text-sm font-medium text-ink">
        {label}
      </label>
      <input
        ref={ref}
        id={id}
        aria-invalid={error ? true : undefined}
        aria-describedby={message ? messageId : undefined}
        className={cn(
          'h-12 w-full rounded-xl bg-surface px-4 text-base text-ink ring-1 transition-shadow outline-none sm:text-[15px]',
          'placeholder:text-ink-subtle focus:ring-2',
          error ? 'ring-expense focus:ring-expense' : 'ring-line focus:ring-accent-strong',
          'disabled:bg-canvas disabled:text-ink-muted',
        )}
        {...rest}
      />
      {message && (
        <p
          id={messageId}
          className={cn(
            'mt-1.5 text-[13px]',
            error ? 'text-expense' : hintTone === 'success' ? 'text-accent-strong' : 'text-ink-muted',
          )}
        >
          {message}
        </p>
      )}
    </div>
  )
}
