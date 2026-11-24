/** 만 14세 미만은 가입할 수 없다 (D-51). 서버도 같은 확인을 필수로 받는다 */
export const AGE_REQUIRED_MESSAGE = '만 14세 이상만 가입할 수 있어요.'

/** 가입 화면의 "만 14세 이상입니다" 확인 (이메일 가입·간편 로그인 가입 공통) */
export function AgeCheck({ checked, error, onChange }: {
  checked: boolean
  error?: string
  onChange: (checked: boolean) => void
}) {
  return (
    <div>
      <label className="flex cursor-pointer items-start gap-2.5 text-sm leading-relaxed">
        <input
          type="checkbox"
          checked={checked}
          onChange={(e) => onChange(e.target.checked)}
          aria-invalid={error ? true : undefined}
          aria-describedby={error ? 'age-error' : undefined}
          className="mt-0.5 size-4 shrink-0 accent-accent-strong"
        />
        <span>만 14세 이상입니다 (필수)</span>
      </label>
      {error && <p id="age-error" className="mt-1.5 text-sm text-expense">{error}</p>}
    </div>
  )
}
