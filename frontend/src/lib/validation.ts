/** 입력 검증 규칙 — 백엔드 Bean Validation / PasswordPolicy 와 같게 유지한다. */

const EMAIL_PATTERN = /^[^\s@]+@[^\s@]+\.[^\s@]+$/
const PASSWORD_PATTERN = /^(?=.*[A-Za-z])(?=.*\d).+$/

export const PASSWORD_HINT = '영문자와 숫자를 포함해 8~64자'

export function validateEmail(value: string): string | undefined {
  const v = value.trim()
  if (!v) return '이메일을 입력해 주세요.'
  if (v.length > 255 || !EMAIL_PATTERN.test(v)) return '이메일 형식이 올바르지 않습니다.'
  return undefined
}

export function validatePassword(value: string): string | undefined {
  if (!value) return '비밀번호를 입력해 주세요.'
  if (value.length < 8 || value.length > 64) return '비밀번호는 8자 이상 64자 이하로 입력해 주세요.'
  if (!PASSWORD_PATTERN.test(value)) return '비밀번호에 영문자와 숫자를 모두 포함해 주세요.'
  return undefined
}

export function validateNickname(value: string): string | undefined {
  const v = value.trim()
  if (!v) return '닉네임을 입력해 주세요.'
  if (v.length > 30) return '닉네임은 30자 이하로 입력해 주세요.'
  return undefined
}

/** 오류가 있는 필드만 남긴다 */
export function compactErrors<T extends Record<string, string | undefined>>(errors: T): Partial<Record<keyof T, string>> {
  return Object.fromEntries(Object.entries(errors).filter(([, v]) => v)) as Partial<Record<keyof T, string>>
}

/** 로그인 후 이동할 경로: 같은 앱 내부 경로만 허용 (오픈 리다이렉트 방지) */
export function safeRedirect(value: string | null): string {
  if (!value || !value.startsWith('/') || value.startsWith('//') || value.startsWith('/\\')) return '/'
  return value
}
