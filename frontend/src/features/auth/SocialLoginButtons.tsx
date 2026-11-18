import type { ReactNode } from 'react'
import { oauthAuthorizeUrl } from '@/api/auth'
import type { OAuthProviderId } from '@/api/users'
import { cn } from '@/lib/cn'
import type { LoginMethod } from '@/lib/lastLogin'
import { useOAuthProviders } from './oauth'

/**
 * 로그인·회원가입 화면의 간편 로그인 버튼 (D-37). 제공자가 하나도 없으면(키 미설정) 아무것도 그리지 않는다.
 * 버튼은 서버의 시작 주소로 페이지를 이동하는 링크다 — 끝나면 /oauth/result 로 돌아온다.
 * 구글은 이 기기에서 로그인했던 계정으로 바로 들어가므로, 그 경우 "다른 구글 계정으로" 링크를 함께 둔다.
 *
 * @param next       끝나고 돌아갈 앱 안 경로 (예: 초대 링크)
 * @param lastMethod 이 기기에서 마지막으로 쓴 로그인 방법 — 해당 버튼에 "최근 사용" 표시
 */
export function SocialLoginButtons({
  next,
  mode = 'login',
  lastMethod = null,
}: {
  next?: string | null
  mode?: 'login' | 'signup'
  lastMethod?: LoginMethod | null
}) {
  const providers = useOAuthProviders()
  if (!providers.data?.length) return null

  return (
    <div className="mt-6">
      <div className="flex items-center gap-3 text-xs text-ink-subtle" aria-hidden="true">
        <span className="h-px flex-1 bg-line" />
        또는
        <span className="h-px flex-1 bg-line" />
      </div>
      <div className="mt-4 space-y-2.5">
        {providers.data.map(({ provider, label }) => (
          <div key={provider}>
            <ProviderLink provider={provider} href={oauthAuthorizeUrl(provider, next)} recent={lastMethod === provider}>
              {label}로 {mode === 'signup' ? '시작하기' : '계속하기'}
            </ProviderLink>
            {provider === 'google' && lastMethod === 'google' && (
              <div className="mt-1 text-center">
                <a
                  href={oauthAuthorizeUrl(provider, next, { chooseAccount: true })}
                  className="inline-flex h-10 items-center px-2 text-sm text-ink-muted underline-offset-4 hover:text-ink hover:underline"
                >
                  다른 구글 계정으로 로그인
                </a>
              </div>
            )}
          </div>
        ))}
      </div>
    </div>
  )
}

/** 버튼 오른쪽 위에 붙는 "최근 사용" 표시. 감싸는 요소가 relative 여야 한다 */
export function RecentBadge() {
  return (
    <span className="pointer-events-none absolute -top-2 right-3 rounded-full bg-accent-soft px-2 py-0.5 text-[11px] leading-4 font-semibold text-accent-strong ring-2 ring-surface">
      최근 사용
    </span>
  )
}

const PROVIDER_STYLE: Record<OAuthProviderId, string> = {
  kakao: 'bg-kakao text-on-kakao hover:bg-kakao-hover',
  google: 'bg-surface text-ink ring-1 ring-line hover:bg-canvas',
}

function ProviderLink({
  provider,
  href,
  recent,
  children,
}: {
  provider: OAuthProviderId
  href: string
  recent: boolean
  children: ReactNode
}) {
  return (
    <a
      href={href}
      className={cn(
        'relative flex h-12 w-full items-center justify-center rounded-xl px-12 text-[15px] font-semibold',
        'transition-[background-color,transform] duration-150 active:scale-[0.98]',
        PROVIDER_STYLE[provider],
      )}
    >
      <span className="absolute left-4 grid size-5 place-items-center">
        <ProviderLogo provider={provider} />
      </span>
      {children}
      {recent && <RecentBadge />}
    </a>
  )
}

/** 제공자 로고 (각 제공자 디자인 가이드의 심벌 — 로고 고유 색은 그대로 둔다) */
export function ProviderLogo({ provider, size = 20 }: { provider: OAuthProviderId; size?: number }) {
  if (provider === 'kakao') {
    return (
      <svg width={size} height={size} viewBox="0 0 24 24" aria-hidden="true">
        <path
          fill="currentColor"
          d="M12 3C6.48 3 2 6.48 2 10.78c0 2.78 1.86 5.21 4.66 6.59-.2.75-.74 2.72-.85 3.14-.13.52.19.51.4.37.17-.11 2.64-1.79 3.71-2.52.68.1 1.37.15 2.08.15 5.52 0 10-3.48 10-7.73S17.52 3 12 3Z"
        />
      </svg>
    )
  }
  return (
    <svg width={size} height={size} viewBox="0 0 24 24" aria-hidden="true">
      <path fill="#4285F4" d="M23.52 12.27c0-.85-.08-1.67-.22-2.45H12v4.64h6.46a5.52 5.52 0 0 1-2.4 3.62v3h3.88c2.27-2.09 3.58-5.17 3.58-8.81Z" />
      <path fill="#34A853" d="M12 24c3.24 0 5.96-1.07 7.94-2.91l-3.88-3.01c-1.07.72-2.45 1.15-4.06 1.15-3.12 0-5.77-2.11-6.71-4.95H1.28v3.11A12 12 0 0 0 12 24Z" />
      <path fill="#FBBC05" d="M5.29 14.28A7.2 7.2 0 0 1 4.91 12c0-.79.14-1.56.38-2.28V6.61H1.28A12 12 0 0 0 0 12c0 1.94.46 3.77 1.28 5.39l4.01-3.11Z" />
      <path fill="#EA4335" d="M12 4.77c1.76 0 3.34.61 4.59 1.8l3.44-3.44C17.95 1.19 15.24 0 12 0A12 12 0 0 0 1.28 6.61l4.01 3.11C6.23 6.88 8.88 4.77 12 4.77Z" />
    </svg>
  )
}
